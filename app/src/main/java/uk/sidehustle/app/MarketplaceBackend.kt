package uk.sidehustle.app

import android.content.Context
import android.net.Uri
import io.github.jan.supabase.gotrue.providers.builtin.Email
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.storage.storage
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * Authenticated marketplace data access.
 * All requests use the public publishable key and are constrained by Supabase RLS.
 * Never add a service-role key to this Android client.
 */
object MarketplaceBackend {
    private val client get() = SideHustleSupabase.client

    @Serializable
    data class ListingRecord(
        val id: String? = null,
        @SerialName("seller_id") val sellerId: String? = null,
        val title: String,
        val description: String,
        val category: String,
        @SerialName("listing_type") val listingType: String,
        @SerialName("price_pence") val pricePence: Int? = null,
        @SerialName("price_label") val priceLabel: String,
        @SerialName("location_name") val locationName: String,
        val status: String = "active",
        @SerialName("created_at") val createdAt: String? = null
    )

    suspend fun createAccount(displayName: String, email: String, password: String): Boolean {
        val createdUser = client.auth.signUpWith(Email, redirectUrl = "sidehustleuk://auth-callback") {
            this.email = email.trim()
            this.password = password
            data = buildJsonObject { put("display_name", displayName.trim()) }
        }
        // Supabase returns an obfuscated user with no identities for a previously registered email.
        return createdUser != null && createdUser.identities.isNullOrEmpty()
    }

    suspend fun sendPasswordReset(email: String) {
        require(email.trim().contains("@")) { "Enter a valid email address." }
        client.auth.resetPasswordForEmail(email = email.trim(), redirectUrl = "sidehustleuk://auth-callback")
    }

    suspend fun updatePassword(newPassword: String) {
        require(newPassword.length >= 8) { "Your new password must be at least 8 characters." }
        client.auth.updateUser { password = newPassword }
    }

    suspend fun resendConfirmationEmail(email: String) {
        require(email.trim().contains("@")) { "Enter a valid email address." }
        withContext(Dispatchers.IO) {
            val endpoint = java.net.URL("${BuildConfig.SUPABASE_URL}/auth/v1/resend")
            val connection = (endpoint.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            }
            try {
                val payload = org.json.JSONObject()
                    .put("type", "signup")
                    .put("email", email.trim())
                    .put("options", org.json.JSONObject().put("emailRedirectTo", "sidehustleuk://auth-callback"))
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val detail = try { org.json.JSONObject(response).optString("msg").ifBlank { org.json.JSONObject(response).optString("message") } } catch (_: Exception) { "" }
                    error(detail.ifBlank { "Email service returned HTTP $code." })
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun signIn(email: String, password: String) {
        client.auth.signInWith(Email) {
            this.email = email.trim()
            this.password = password
        }
    }

    suspend fun signOut() {
        client.auth.signOut()
    }

    suspend fun currentUserId(): String? = client.auth.currentUserOrNull()?.id

    suspend fun loadActiveListings(): List<ListingRecord> =
        client.from("listings").select {
            filter { eq("status", "active") }
            limit(50)
        }.decodeList()

    data class NearbyMapPin(
        val listingId: String,
        val latitude: Double,
        val longitude: Double,
        val approximateDistanceMiles: Double
    )

    private suspend fun authenticatedRestRequest(path: String, method: String, body: org.json.JSONObject): String =
        withContext(Dispatchers.IO) {
            val accessToken = client.auth.currentAccessTokenOrNull()
                ?: error("Sign in to use nearby marketplace locations.")
            val endpoint = java.net.URL("${BuildConfig.SUPABASE_URL}/rest/v1/$path")
            val connection = (endpoint.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 20000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            try {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val detail = try {
                        val json = org.json.JSONObject(response)
                        json.optString("message").ifBlank { json.optString("hint") }
                    } catch (_: Exception) { "" }
                    error(detail.ifBlank { "Marketplace location service returned HTTP $code." })
                }
                response
            } finally {
                connection.disconnect()
            }
        }

    suspend fun savePrivateListingLocation(listingId: String, latitude: Double, longitude: Double) {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Invalid map location." }
        authenticatedRestRequest(
            "listing_locations?on_conflict=listing_id",
            "POST",
            org.json.JSONObject()
                .put("listing_id", listingId)
                .put("seller_id", currentUserId())
                .put("latitude", latitude)
                .put("longitude", longitude)
        )
    }

    suspend fun loadNearbyMapPins(latitude: Double, longitude: Double, radiusMeters: Double = 25000.0): List<NearbyMapPin> {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Invalid search location." }
        val response = authenticatedRestRequest(
            "rpc/nearby_listing_map_pins",
            "POST",
            org.json.JSONObject()
                .put("p_latitude", latitude)
                .put("p_longitude", longitude)
                .put("p_radius_meters", radiusMeters)
        )
        val array = org.json.JSONArray(response)
        return (0 until array.length()).mapNotNull { index ->
            val row = array.optJSONObject(index) ?: return@mapNotNull null
            val id = row.optString("listing_id")
            if (id.isBlank()) null else NearbyMapPin(
                listingId = id,
                latitude = row.optDouble("map_latitude"),
                longitude = row.optDouble("map_longitude"),
                approximateDistanceMiles = row.optDouble("approximate_distance_miles")
            )
        }
    }

    suspend fun publishListing(
        title: String,
        description: String,
        category: String,
        isService: Boolean,
        priceLabel: String,
        location: String,
        isTrade: Boolean = false
    ): String {
        val userId = currentUserId() ?: error("Sign in before publishing a listing.")
        val cleanTitle = title.trim()
        val cleanCategory = category.trim()
        val cleanPrice = priceLabel.trim()
        val cleanLocation = location.trim()
        require(cleanTitle.length in 3..120) { "Enter a listing title between 3 and 120 characters." }
        require(cleanCategory.isNotBlank()) { "Choose a category for your listing." }
        require(cleanPrice.isNotBlank()) { "Add a price, rate or trade description." }
        require(cleanLocation.isNotBlank()) { "Add your town or area." }
        val numericPrice = Regex("\\d+(?:\\.\\d{1,2})?")
            .find(cleanPrice.replace(",", ""))
            ?.value
            ?.toBigDecimalOrNull()
            ?.multiply(java.math.BigDecimal(100))
            ?.toInt()
        val id = UUID.randomUUID().toString()
        val record = NewListingRecord(
            id = id,
            sellerId = userId,
            title = cleanTitle,
            description = description.trim(),
            category = cleanCategory,
            listingType = if (isService) "service" else if (isTrade) "swap" else "item",
            pricePence = numericPrice,
            priceLabel = cleanPrice,
            locationName = cleanLocation
        )
        // Omit read-only nullable fields so Postgres can apply defaults.
        client.from("listings").insert(record)
        return id
    }

    @Serializable
    data class NewListingRecord(
        val id: String,
        @SerialName("seller_id") val sellerId: String,
        val title: String,
        val description: String,
        val category: String,
        @SerialName("listing_type") val listingType: String,
        @SerialName("price_pence") val pricePence: Int?,
        @SerialName("price_label") val priceLabel: String,
        @SerialName("location_name") val locationName: String,
        val status: String = "active",
        @SerialName("offers_enabled") val offersEnabled: Boolean = false
    )

    @Serializable
    data class ListingImageRecord(
        @SerialName("listing_id") val listingId: String,
        @SerialName("owner_id") val ownerId: String,
        @SerialName("storage_path") val storagePath: String,
        @SerialName("sort_order") val sortOrder: Int
    )

    suspend fun attachListingPhoto(listingId: String, storagePath: String, sortOrder: Int) {
        val userId = currentUserId() ?: error("Sign in before attaching photos.")
        client.from("listing_images").insert(
            ListingImageRecord(listingId, userId, storagePath, sortOrder)
        )
    }

    suspend fun uploadListingPhoto(context: Context, listingId: String, uri: Uri): String {
        val userId = currentUserId() ?: error("Sign in before uploading photos.")
        val bytes = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 10 * 1024 * 1024) { "Each photo must be 10 MB or smaller." }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: error("Could not read the selected photo.")
        }
        require(bytes.size <= 10 * 1024 * 1024) { "Each photo must be 10 MB or smaller." }
        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
        require(mime in setOf("image/jpeg", "image/png", "image/webp")) {
            "Choose a JPG, PNG or WebP image."
        }
        val extension = when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val path = "$userId/$listingId/${UUID.randomUUID()}.$extension"
        client.storage.from("listing-photos").upload(path, bytes)
        return path
    }


    @Serializable
    data class FavouriteRecord(
        @SerialName("listing_id") val listingId: String,
        @SerialName("user_id") val userId: String
    )

    @Serializable
    data class ConversationRecord(
        val id: String,
        @SerialName("listing_id") val listingId: String? = null,
        @SerialName("created_at") val createdAt: String? = null
    )

    @Serializable
    data class MessageRecord(
        val id: String? = null,
        @SerialName("conversation_id") val conversationId: String,
        @SerialName("sender_id") val senderId: String,
        val body: String,
        @SerialName("created_at") val createdAt: String? = null
    )

    suspend fun loadFavouriteIds(): Set<String> {
        val userId = currentUserId() ?: return emptySet()
        return client.from("favourites").select {
            filter { eq("user_id", userId) }
        }.decodeList<FavouriteRecord>().map { it.listingId }.toSet()
    }

    suspend fun setFavourite(listingId: String, isSaved: Boolean) {
        val userId = currentUserId() ?: error("Sign in to save listings.")
        if (isSaved) {
            client.from("favourites").insert(FavouriteRecord(listingId, userId))
        } else {
            client.from("favourites").delete {
                filter {
                    eq("listing_id", listingId)
                    eq("user_id", userId)
                }
            }
        }
    }

    suspend fun loadListingImageUrls(listingIds: List<String>): Map<String, List<String>> {
        if (listingIds.isEmpty()) return emptyMap()
        val records = client.from("listing_images").select {
            filter { isIn("listing_id", listingIds) }
            order("sort_order", io.github.jan.supabase.postgrest.query.Order.ASCENDING)
        }.decodeList<ListingImageRecord>()
        return records.groupBy { it.listingId }.mapValues { (_, rows) ->
            rows.mapNotNull { record ->
                try { createSignedPhotoUrl(record.storagePath) } catch (_: Exception) { null }
            }
        }
    }

    private suspend fun createSignedPhotoUrl(storagePath: String): String {
        val encodedPath = storagePath.split("/").joinToString("/") {
            java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20")
        }
        return "${BuildConfig.SUPABASE_URL}/storage/v1/object/public/listing-photos/$encodedPath"
    }

    suspend fun startListingConversation(listingId: String): String {
        val response = authenticatedRestRequest(
            "rpc/start_listing_conversation",
            "POST",
            org.json.JSONObject().put("p_listing_id", listingId)
        )
        val id = try { org.json.JSONArray(response).optString(0) } catch (_: Exception) {
            response.trim().trim('"')
        }
        require(id.isNotBlank()) { "Could not start this conversation." }
        return id
    }

    suspend fun loadConversations(): List<ConversationRecord> =
        client.from("conversations").select {
            order("updated_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
            limit(100)
        }.decodeList()

    suspend fun loadMessages(conversationId: String): List<MessageRecord> =
        client.from("messages").select {
            filter { eq("conversation_id", conversationId) }
            order("created_at", io.github.jan.supabase.postgrest.query.Order.ASCENDING)
            limit(200)
        }.decodeList()

    @Serializable
    data class TradeOfferRecord(
        @SerialName("listing_id") val listingId: String,
        @SerialName("proposer_id") val proposerId: String,
        @SerialName("owner_id") val ownerId: String,
        @SerialName("offered_listing_id") val offeredListingId: String? = null,
        @SerialName("cash_adjustment_pence") val cashAdjustmentPence: Int = 0,
        val message: String = "",
        val status: String = "pending"
    )

    @Serializable
    data class NotificationRecord(
        val id: String,
        val kind: String,
        val title: String,
        val body: String = "",
        @SerialName("read_at") val readAt: String? = null,
        @SerialName("created_at") val createdAt: String? = null
    )

    suspend fun loadNotifications(): List<NotificationRecord> =
        client.from("notifications").select {
            order("created_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
            limit(100)
        }.decodeList()

    suspend fun markNotificationRead(notificationId: String) {
        authenticatedRestRequest(
            "notifications?id=eq.$notificationId",
            "PATCH",
            org.json.JSONObject().put("read_at", java.time.Instant.now().toString())
        )
    }

    @Serializable
    data class OrderView(
        val id: String,
        @SerialName("listing_id") val listingId: String,
        @SerialName("listing_title") val listingTitle: String,
        @SerialName("amount_pence") val amountPence: Int,
        val status: String,
        @SerialName("delivery_status") val deliveryStatus: String
    )

    suspend fun loadMyOrders(): List<OrderView> =
        client.from("orders").select {
            order("created_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
            limit(100)
        }.decodeList()

    @Serializable
    data class TradeOfferView(
        val id: String,
        @SerialName("listing_id") val listingId: String,
        @SerialName("proposer_id") val proposerId: String,
        @SerialName("owner_id") val ownerId: String,
        @SerialName("cash_adjustment_pence") val cashAdjustmentPence: Int = 0,
        val message: String = "",
        val status: String = "pending"
    )

    @Serializable
    data class ServiceBookingView(
        val id: String,
        @SerialName("listing_id") val listingId: String,
        @SerialName("customer_id") val customerId: String,
        @SerialName("provider_id") val providerId: String,
        @SerialName("customer_message") val customerMessage: String = "",
        @SerialName("agreed_price_pence") val agreedPricePence: Int? = null,
        val status: String = "requested"
    )

    suspend fun loadTradeOffers(): List<TradeOfferView> =
        client.from("trade_offers").select {
            order("created_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
            limit(100)
        }.decodeList()

    suspend fun loadServiceBookings(): List<ServiceBookingView> =
        client.from("service_bookings").select {
            order("created_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
            limit(100)
        }.decodeList()

    suspend fun respondToTradeOffer(offerId: String, status: String) {
        require(status in setOf("accepted", "declined", "withdrawn")) { "Invalid trade response." }
        authenticatedRestRequest("trade_offers?id=eq.$offerId", "PATCH", org.json.JSONObject().put("status", status))
    }

    suspend fun respondToServiceBooking(bookingId: String, status: String) {
        require(status in setOf("accepted", "declined", "cancelled", "completed")) { "Invalid booking response." }
        authenticatedRestRequest("service_bookings?id=eq.$bookingId", "PATCH", org.json.JSONObject().put("status", status))
    }

    @Serializable
    data class ServiceBookingRecord(
        @SerialName("listing_id") val listingId: String,
        @SerialName("customer_id") val customerId: String,
        @SerialName("provider_id") val providerId: String,
        @SerialName("customer_message") val customerMessage: String = "",
        val status: String = "requested"
    )

    suspend fun createTradeOffer(listingId: String, ownerId: String, cashAdjustmentPence: Int, message: String) {
        val proposerId = currentUserId() ?: error("Sign in to make a trade offer.")
        require(proposerId != ownerId) { "You cannot make an offer on your own listing." }
        require(cashAdjustmentPence >= 0) { "Cash adjustment cannot be negative." }
        require(message.length <= 2000) { "Your offer message is too long." }
        client.from("trade_offers").insert(
            TradeOfferRecord(listingId, proposerId, ownerId, cashAdjustmentPence = cashAdjustmentPence, message = message.trim())
        )
    }

    suspend fun requestServiceBooking(listingId: String, providerId: String, message: String) {
        val customerId = currentUserId() ?: error("Sign in to request a service.")
        require(customerId != providerId) { "You cannot book your own service." }
        require(message.length <= 2000) { "Your booking message is too long." }
        client.from("service_bookings").insert(
            ServiceBookingRecord(listingId, customerId, providerId, customerMessage = message.trim())
        )
    }

    @Serializable
    data class NewMessageRecord(
        @SerialName("conversation_id") val conversationId: String,
        @SerialName("sender_id") val senderId: String,
        val body: String
    )

    suspend fun sendMessage(conversationId: String, body: String) {
        val senderId = currentUserId() ?: error("Sign in to send messages.")
        val clean = body.trim()
        require(clean.isNotBlank() && clean.length <= 2000) { "Messages must be between 1 and 2,000 characters." }
        client.from("messages").insert(NewMessageRecord(conversationId = conversationId, senderId = senderId, body = clean))
    }

    data class PayPalCheckoutStart(val orderId: String, val approvalUrl: String)

    private suspend fun callPaymentFunction(functionName: String, payload: org.json.JSONObject): org.json.JSONObject =
        withContext(Dispatchers.IO) {
            val accessToken = client.auth.currentAccessTokenOrNull()
                ?: error("Your session has expired. Please sign in again.")
            val endpoint = java.net.URL("${BuildConfig.SUPABASE_URL}/functions/v1/$functionName")
            val connection = (endpoint.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                setRequestProperty("Authorization", "Bearer $accessToken")
            }
            try {
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = if (response.isBlank()) org.json.JSONObject() else org.json.JSONObject(response)
                if (code !in 200..299) error(json.optString("error").ifBlank { "Payment service returned HTTP $code." })
                json
            } finally {
                connection.disconnect()
            }
        }

    suspend fun createPayPalOrder(listingId: String): PayPalCheckoutStart {
        val result = callPaymentFunction(
            "paypal-create-order",
            org.json.JSONObject().put("listingId", listingId)
        )
        val orderId = result.optString("orderId")
        val approvalUrl = result.optString("approvalUrl")
        require(orderId.isNotBlank() && approvalUrl.startsWith("https://")) {
            "PayPal did not return a valid approval link."
        }
        return PayPalCheckoutStart(orderId, approvalUrl)
    }


    suspend fun startPayPalSellerOnboarding(): String {
        val result = callPaymentFunction("paypal-seller-onboarding", org.json.JSONObject())
        val url = result.optString("actionUrl")
        require(url.startsWith("https://")) { "PayPal did not return a valid seller setup link." }
        return url
    }

    suspend fun completePayPalSellerOnboarding(merchantId: String, permissionsGranted: String): Boolean {
        val result = callPaymentFunction(
            "paypal-seller-complete",
            org.json.JSONObject().put("merchantId", merchantId).put("permissionsGranted", permissionsGranted)
        )
        return result.optBoolean("active", false)
    }

    suspend fun capturePayPalOrder(orderId: String): Boolean {
        val result = callPaymentFunction(
            "paypal-capture-order",
            org.json.JSONObject().put("orderId", orderId)
        )
        return result.optBoolean("success", false)
    }

}
