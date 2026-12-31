package uk.sidehustle.app

import android.os.Bundle
import android.media.AudioManager
import android.media.ToneGenerator
import android.view.HapticFeedbackConstants
import android.content.Intent
import android.Manifest
import android.content.Context
import android.location.Geocoder
import android.location.LocationManager
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalView
import coil.compose.AsyncImage
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.gotrue.handleDeeplinks

private val Ink = Color(0xFFF5F7F5)
private val Panel = Color(0xFFFFFFFF)
private val Lime = Color(0xFF218653)
private val Muted = Color(0xFF68766E)
private val MainText = Color(0xFF17231D)
private val SoftPanel = Color(0xFFF0F4F1)

private val LocalTapFeedback = staticCompositionLocalOf<() -> Unit> { {} }

private fun Modifier.sideHustleClickable(onClick: () -> Unit): Modifier = composed {
    val feedback = LocalTapFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 650f),
        label = "press interaction"
    )
    graphicsLayer { scaleX = pressScale; scaleY = pressScale }
        .clickable(interactionSource = interactionSource, indication = LocalIndication.current) {
            feedback()
            onClick()
        }
}

private data class Listing(
    val title: String, val category: String, val price: String,
    val location: String, val seller: String, val description: String,
    val service: Boolean = false,
    val imageUrl: String = "",
    val imageUris: List<String> = emptyList(),
    val id: String? = null,
    val isTrade: Boolean = false,
    val sellerId: String? = null
)

class MainActivity : ComponentActivity() {
    private val authVerified = mutableStateOf(false)
    private val passwordRecovery = mutableStateOf(false)
    private val paypalReturnOrderId = mutableStateOf<String?>(null)
    private val paypalSellerReturn = mutableStateOf<Pair<String, String>?>(null)

    private fun isPasswordRecoveryIntent(intent: Intent): Boolean {
        val uri = intent.data ?: return false
        return (uri.fragment.orEmpty() + "&" + uri.query.orEmpty())
            .contains("type=recovery", ignoreCase = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        passwordRecovery.value = isPasswordRecoveryIntent(intent)
        SideHustleSupabase.client.handleDeeplinks(intent) {
            authVerified.value = true
        }
        if (intent.data?.host == "paypal-return") paypalReturnOrderId.value = intent.data?.getQueryParameter("orderId")
        if (intent.data?.host == "paypal-seller-return") {
            val data = intent.data
            paypalSellerReturn.value = Pair(data?.getQueryParameter("merchantIdInPayPal").orEmpty(), data?.getQueryParameter("permissionsGranted").orEmpty())
        }
        setContent { MarketplaceApp(authVerified.value, passwordRecovery.value, paypalReturnOrderId.value, paypalSellerReturn.value) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        passwordRecovery.value = isPasswordRecoveryIntent(intent)
        SideHustleSupabase.client.handleDeeplinks(intent) {
            authVerified.value = true
        }
        if (intent.data?.host == "paypal-return") paypalReturnOrderId.value = intent.data?.getQueryParameter("orderId")
        if (intent.data?.host == "paypal-seller-return") {
            val data = intent.data
            paypalSellerReturn.value = Pair(data?.getQueryParameter("merchantIdInPayPal").orEmpty(), data?.getQueryParameter("permissionsGranted").orEmpty())
        }
    }
}

@Composable
private fun MarketplaceApp(authVerified: Boolean, passwordRecovery: Boolean, paypalReturnOrderId: String?, paypalSellerReturn: Pair<String, String>?) {
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("All") }
    var listings by remember { mutableStateOf(emptyList<Listing>()) }
    var saved by remember { mutableStateOf(setOf<String>()) }
    var selected by remember { mutableStateOf<Listing?>(null) }
    var checkoutListing by remember { mutableStateOf<Listing?>(null) }
    var showPost by remember { mutableStateOf(false) }
    var showActivity by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var signedIn by remember { mutableStateOf(false) }
    var authBusy by remember { mutableStateOf(false) }
    var awaitingEmailConfirmation by remember { mutableStateOf(false) }
    var passwordResetMode by remember { mutableStateOf(passwordRecovery) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var currentUserId by remember { mutableStateOf<String?>(null) }
    var conversations by remember { mutableStateOf<List<MarketplaceBackend.ConversationRecord>>(emptyList()) }
    var activeConversationId by remember { mutableStateOf<String?>(null) }
    var conversationMessages by remember { mutableStateOf<List<MarketplaceBackend.MessageRecord>>(emptyList()) }
    var tradeOffers by remember { mutableStateOf<List<MarketplaceBackend.TradeOfferView>>(emptyList()) }
    var serviceBookings by remember { mutableStateOf<List<MarketplaceBackend.ServiceBookingView>>(emptyList()) }
    var orders by remember { mutableStateOf<List<MarketplaceBackend.OrderView>>(emptyList()) }
    var notifications by remember { mutableStateOf<List<MarketplaceBackend.NotificationRecord>>(emptyList()) }
    var showNotifications by remember { mutableStateOf(false) }

    suspend fun refreshRemoteListings() {
        withTimeout(25000) {
            val remote = MarketplaceBackend.loadActiveListings()
            val photosByListing = try {
                MarketplaceBackend.loadListingImageUrls(remote.mapNotNull { it.id })
            } catch (_: Exception) {
                emptyMap()
            }
            listings = remote.map { row ->
                val photoUrls = row.id?.let { photosByListing[it] }.orEmpty()
                Listing(row.title, row.category, row.priceLabel, row.locationName,
                    "SIDEHUSTLE seller", row.description, row.listingType == "service",
                    imageUris = photoUrls, id = row.id, isTrade = row.listingType == "swap", sellerId = row.sellerId)
            }
        }
    }

    suspend fun refreshAccountData() {
        withTimeout(30000) {
            currentUserId = MarketplaceBackend.currentUserId()
            saved = MarketplaceBackend.loadFavouriteIds()
            conversations = MarketplaceBackend.loadConversations()
            tradeOffers = MarketplaceBackend.loadTradeOffers()
            serviceBookings = MarketplaceBackend.loadServiceBookings()
            orders = MarketplaceBackend.loadMyOrders()
            notifications = MarketplaceBackend.loadNotifications()
        }
    }
    LaunchedEffect(authVerified, passwordRecovery) {
        if (passwordRecovery) {
            passwordResetMode = true
            showAccount = false
            awaitingEmailConfirmation = false
            message = "Choose a new password for your SIDEHUSTLE UK account."
        } else if (authVerified) {
            try {
                if (MarketplaceBackend.currentUserId() != null) {
                    signedIn = true
                    email = SideHustleSupabase.client.auth.currentUserOrNull()?.email ?: email
                    name = email.substringBefore("@").ifBlank { "Member" }
                    awaitingEmailConfirmation = false
                    showAccount = false
                    tab = 0
                    message = "Email verified successfully. Your account is ready."
                    refreshRemoteListings()
                    refreshAccountData()
                }
            } catch (e: Exception) {
                message = "Email verified, but marketplace refresh failed. Please reopen Explore."
            }
        }
    }
    LaunchedEffect(paypalReturnOrderId) {
        val returnedOrderId = paypalReturnOrderId
        if (!returnedOrderId.isNullOrBlank()) {
            try {
                val result = MarketplaceBackend.capturePayPalOrder(returnedOrderId)
                message = if (result) "PayPal payment completed. Your order is confirmed." else "PayPal has not confirmed this payment yet."
                checkoutListing = null
            } catch (e: Exception) {
                message = "PayPal payment could not be confirmed: ${e.message ?: "please contact support"}"
            }
        }
    }
    LaunchedEffect(paypalSellerReturn) {
        val sellerReturn = paypalSellerReturn
        if (sellerReturn != null && sellerReturn.first.isNotBlank()) {
            try {
                val active = MarketplaceBackend.completePayPalSellerOnboarding(sellerReturn.first, sellerReturn.second)
                message = if (active) "Your PayPal seller account is connected and ready." else "PayPal connection received. Final activation is pending."
            } catch (e: Exception) {
                message = "Could not verify PayPal seller account: ${e.message ?: "please try again"}"
            }
        }
    }
    LaunchedEffect(Unit) {
        try {
            val userId = MarketplaceBackend.currentUserId()
            if (userId != null) {
                signedIn = true
                email = SideHustleSupabase.client.auth.currentUserOrNull()?.email ?: ""
                name = email.substringBefore("@").ifBlank { "Member" }
            }
            refreshRemoteListings()
            if (userId != null) refreshAccountData()
        } catch (e: Exception) {
            message = "Online marketplace unavailable: ${e.message ?: "check connection"}"
        }
    }
    LaunchedEffect(signedIn) {
        if (signedIn) {
            try { refreshAccountData() }
            catch (e: Exception) { message = "Could not load your saved items and messages: ${e.message ?: "please retry"}" }
        } else {
            currentUserId = null
            saved = emptySet()
            conversations = emptyList()
            tradeOffers = emptyList()
            serviceBookings = emptyList()
            orders = emptyList()
            notifications = emptyList()
            showNotifications = false
            activeConversationId = null
            conversationMessages = emptyList()
        }
    }
    LaunchedEffect(activeConversationId) {
        val conversationId = activeConversationId
        if (conversationId != null) {
            while (true) {
                try { conversationMessages = withTimeout(12000) { MarketplaceBackend.loadMessages(conversationId) } }
                catch (e: Exception) { message = "Could not refresh messages: ${e.message ?: "connection issue"}" }
                kotlinx.coroutines.delay(5000)
            }
        } else conversationMessages = emptyList()
    }
    var locationLabel by remember { mutableStateOf("Location not set") }
    var currentCoordinates by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var nearbyPins by remember { mutableStateOf<List<MarketplaceBackend.NearbyMapPin>>(emptyList()) }
    var showMap by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val view = LocalView.current
    var soundEnabled by remember { mutableStateOf(true) }
    val tapTone = remember { ToneGenerator(AudioManager.STREAM_SYSTEM, 32) }
    DisposableEffect(tapTone) { onDispose { tapTone.release() } }
    val tapFeedback: () -> Unit = {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (soundEnabled) tapTone.startTone(ToneGenerator.TONE_PROP_ACK, 48)
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            scope.launch {
                val coords = withContext(Dispatchers.IO) { requestCurrentCoordinates(context) }
                currentCoordinates = coords
                locationLabel = withContext(Dispatchers.IO) {
                    readApproximateArea(context) ?: "Location available"
                }
                if (coords != null && signedIn) {
                    try { nearbyPins = MarketplaceBackend.loadNearbyMapPins(coords.first, coords.second) }
                    catch (e: Exception) { message = "Could not load nearby listings: ${e.message ?: "try again"}" }
                } else if (coords == null) {
                    message = "Location permission is on, but no location fix is available yet. Turn on Location and try again."
                }
            }
        } else message = "Location permission was declined. You can still browse the marketplace."
    }
    val locateUser: () -> Unit = {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fine || coarse) {
            scope.launch {
                val coords = withContext(Dispatchers.IO) { requestCurrentCoordinates(context) }
                currentCoordinates = coords
                locationLabel = withContext(Dispatchers.IO) {
                    readApproximateArea(context) ?: "Location unavailable · turn on device location"
                }
                if (coords != null && signedIn) {
                    try { nearbyPins = MarketplaceBackend.loadNearbyMapPins(coords.first, coords.second) }
                    catch (e: Exception) { message = "Could not load nearby listings: ${e.message ?: "try again"}" }
                } else if (!signedIn) {
                    message = "Sign in to load nearby marketplace listings. Your location stays private."
                }
            }
        } else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Lime, onPrimary = Color.White, background = Ink, surface = Panel, onSurface = MainText, onBackground = MainText, secondary = Color(0xFF47745A))) {
      CompositionLocalProvider(LocalTapFeedback provides tapFeedback) {
        Scaffold(
            containerColor = Ink,
            bottomBar = {
                NavigationBar(containerColor = Panel, tonalElevation = 8.dp) {
                    val labels = listOf("Home", "Explore", "Sell", "Inbox", "Saved", "Account")
                    val icons = listOf(Icons.Default.Home, Icons.Default.Search, Icons.Default.AddBox, Icons.Default.ChatBubbleOutline, Icons.Default.Bookmark, Icons.Default.Person)
                    labels.forEachIndexed { i, label ->
                        val iconScale by animateFloatAsState(
                            targetValue = if (tab == i) 1.13f else 1f,
                            animationSpec = spring(dampingRatio = 0.58f, stiffness = 520f),
                            label = "navigation icon scale"
                        )
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tapFeedback(); tab = i; selected = null; showActivity = false; showNotifications = false; activeConversationId = null },
                            icon = { Icon(icons[i], contentDescription = label, modifier = Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale }) },
                            label = { Text(label, fontSize = 10.sp) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.White, selectedTextColor = Lime, indicatorColor = Lime, unselectedIconColor = Muted, unselectedTextColor = Muted)
                        )
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("SIDEHUSTLE UK", color = Lime, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)
                        Text("Marketplace", color = MainText, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { tapFeedback(); soundEnabled = !soundEnabled }) {
                        Icon(if (soundEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff, contentDescription = if (soundEnabled) "Turn sounds off" else "Turn sounds on", tint = Lime)
                    }
                    IconButton(onClick = { tapFeedback(); tab = 5; showActivity = false; showNotifications = false; activeConversationId = null }) { Icon(Icons.Default.AccountCircle, contentDescription = "Account", tint = Lime) }
                    IconButton(onClick = {
                        tapFeedback()
                        if (!signedIn) { showAccount = true; message = "Sign in to view notifications." }
                        else {
                            showNotifications = true
                            scope.launch { try { notifications = MarketplaceBackend.loadNotifications() } catch (e: Exception) { message = e.message ?: "Could not load notifications" } }
                        }
                    }) {
                        Icon(Icons.Default.Notifications, contentDescription = "Notifications", tint = Lime)
                    }
                }

                val activeScreen = when {
                    passwordResetMode -> "password-reset"
                    showNotifications -> "notifications"
                    showActivity -> "activity"
                    showPost && !showAccount && !awaitingEmailConfirmation -> "post"
                    awaitingEmailConfirmation -> "email-confirmation"
                    showAccount -> "account"
                    checkoutListing != null -> "checkout"
                    selected != null -> "listing-detail"
                    else -> "tab-$tab"
                }
                AnimatedContent(
                    targetState = activeScreen,
                    transitionSpec = {
                        (fadeIn(tween(210)) + slideInHorizontally(tween(230)) { it / 18 }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { -it / 22 })
                    },
                    label = "futuristic screen transitions"
                ) { _ ->
                when {
                    passwordResetMode -> PasswordResetScreen(
                        busy = authBusy || !authVerified,
                        onSave = { newPassword ->
                            authBusy = true
                            scope.launch {
                                try {
                                    MarketplaceBackend.updatePassword(newPassword)
                                    passwordResetMode = false
                                    signedIn = true
                                    showAccount = false
                                    message = "Your SIDEHUSTLE UK account password has been updated. You can now sign in normally."
                                    refreshRemoteListings()
                                    refreshAccountData()
                                } catch (e: Exception) {
                                    message = "Could not update your password: ${e.message ?: "please try again"}"
                                } finally { authBusy = false }
                            }
                        }
                    )
                    showPost && !showAccount && !awaitingEmailConfirmation -> PostListingScreen(busy = authBusy, onCancel = { showPost = false }, currentLocationReady = currentCoordinates != null, onGetCurrentLocation = locateUser, onPublish = { title, cat, price, location, desc, service, trade, imageUris, showApproximateOnMap ->
                        if (!signedIn) {
                            message = "Create an account or sign in before publishing."
                            showAccount = true
                        } else {
                            authBusy = true
                            scope.launch {
                                try {
                                    val id = MarketplaceBackend.publishListing(title, desc, cat, service, price, location, trade)
                                    var mapPinSaved = true
                                    if (showApproximateOnMap) {
                                        val coords = currentCoordinates
                                        if (coords != null) {
                                            try { MarketplaceBackend.savePrivateListingLocation(id, coords.first, coords.second) }
                                            catch (_: Exception) { mapPinSaved = false }
                                        }
                                    }
                                    var photoFailures = 0
                                    imageUris.forEachIndexed { index, uri ->
                                        try {
                                            val path = MarketplaceBackend.uploadListingPhoto(context, id, android.net.Uri.parse(uri))
                                            MarketplaceBackend.attachListingPhoto(id, path, index)
                                        } catch (_: Exception) { photoFailures++ }
                                    }
                                    listings = listOf(Listing(title, cat, price, location, name, desc, service, imageUris = imageUris, id = id, isTrade = trade)) + listings
                                    showPost = false
                                    tab = 1
                                    message = when {
                                        photoFailures > 0 -> "Your listing is live, but $photoFailures photo(s) could not be uploaded. You can edit the listing and add them again."
                                        !mapPinSaved -> "Your listing is live, but its approximate map pin could not be saved."
                                        showApproximateOnMap && currentCoordinates == null -> "Your listing is live. Add your approximate map area later from the listing."
                                        else -> "Your listing has been published to the shared marketplace."
                                    }
                                } catch (e: Exception) {
                                    message = "Could not publish listing: ${e.message ?: "please try again"}"
                                } finally { authBusy = false }
                            }
                        }
                    })
                    showNotifications -> NotificationScreen(
                        notifications = notifications,
                        onBack = { showNotifications = false },
                        onRead = { id ->
                            scope.launch {
                                try {
                                    MarketplaceBackend.markNotificationRead(id)
                                    notifications = MarketplaceBackend.loadNotifications()
                                } catch (e: Exception) { message = "Could not update notification: " + (e.message ?: "please retry") }
                            }
                        }
                    )
                    showActivity -> ActivityScreen(
                        tradeOffers = tradeOffers,
                        serviceBookings = serviceBookings,
                        orders = orders,
                        listings = listings,
                        currentUserId = currentUserId,
                        onBack = { showActivity = false },
                        onTradeResponse = { id, status ->
                            scope.launch {
                                try {
                                    MarketplaceBackend.respondToTradeOffer(id, status)
                                    refreshAccountData()
                                    message = "Trade offer updated."
                                } catch (e: Exception) { message = "Could not update trade offer: ${e.message ?: "please retry"}" }
                            }
                        },
                        onBookingResponse = { id, status ->
                            scope.launch {
                                try {
                                    MarketplaceBackend.respondToServiceBooking(id, status)
                                    refreshAccountData()
                                    message = "Service request updated."
                                } catch (e: Exception) { message = "Could not update service request: ${e.message ?: "please retry"}" }
                            }
                        }
                    )
                    awaitingEmailConfirmation -> EmailConfirmationScreen(
                        email = email,
                        busy = authBusy,
                        onResend = {
                            authBusy = true
                            scope.launch {
                                try {
                                    MarketplaceBackend.resendConfirmationEmail(email)
                                    message = "A new confirmation email has been requested. Check your inbox and spam folder."
                                } catch (e: Exception) {
                                    message = "Could not resend confirmation email: ${e.message ?: "please try again later"}"
                                } finally { authBusy = false }
                            }
                        },
                        onBackToSignIn = { awaitingEmailConfirmation = false; showAccount = true }
                    )
                    showAccount -> AccountScreen(name, { name = it }, email, { email = it }, authBusy,
                        onSignIn = { password ->
                            authBusy = true
                            scope.launch {
                                try {
                                    MarketplaceBackend.signIn(email, password)
                                    signedIn = true
                                    name = name.ifBlank { email.substringBefore("@") }
                                    showAccount = false
                                    refreshRemoteListings()
                                    refreshAccountData()
                                    message = "Signed in. You are connected to the shared marketplace."
                                } catch (e: Exception) {
                                    val detail = e.message ?: "check your details"
                                    if (detail.contains("confirm", ignoreCase = true) || detail.contains("not verified", ignoreCase = true)) {
                                        awaitingEmailConfirmation = true
                                        showAccount = false
                                        message = "Please confirm your email address before signing in."
                                    } else {
                                        message = "Sign-in failed: $detail"
                                    }
                                }
                                finally { authBusy = false }
                            }
                        },
                        onCreate = { password ->
                            authBusy = true
                            scope.launch {
                                try {
                                    val mayAlreadyExist = MarketplaceBackend.createAccount(name, email, password)
                                    if (mayAlreadyExist) {
                                        message = "This email may already have a SIDEHUSTLE UK account. Try signing in, or use Forgot password to recover it."
                                    } else {
                                        awaitingEmailConfirmation = true
                                        showAccount = false
                                        message = "We've requested your SIDEHUSTLE UK account confirmation email. Check your inbox and spam folder."
                                    }
                                } catch (e: Exception) {
                                    val detail = e.message ?: "please try again"
                                    message = when {
                                        detail.contains("already registered", ignoreCase = true) ->
                                            "This email already has a SIDEHUSTLE UK account. Sign in or use Forgot password to recover access."
                                        detail.contains("email_address_not_authorized", ignoreCase = true) ->
                                            "Email verification is not yet enabled for new customer addresses. SIDEHUSTLE UK needs a verified email provider."
                                        else -> "Account creation failed: $detail"
                                    }
                                }
                                finally { authBusy = false }
                            }
                        },
                        onForgotPassword = {
                            if (!email.contains("@")) {
                                message = "Enter your email address first, then tap Forgot password."
                            } else {
                                authBusy = true
                                scope.launch {
                                    try {
                                        MarketplaceBackend.sendPasswordReset(email)
                                        message = "If a SIDEHUSTLE UK account is registered with that email, a password reset link has been sent. Check your inbox and spam folder."
                                    } catch (e: Exception) {
                                        message = "Could not send a password reset email: ${e.message ?: "please try again"}"
                                    } finally { authBusy = false }
                                }
                            }
                        },
                        onSignOut = {
                            authBusy = true
                            scope.launch { try { MarketplaceBackend.signOut(); signedIn = false; name = ""; message = "Signed out." } catch (e: Exception) { message = e.message ?: "Sign-out failed" } finally { authBusy = false } }
                        },
                        onCancel = { showAccount = false })
                    checkoutListing != null -> CheckoutScreen(checkoutListing!!, { checkoutListing = null }, { method ->
                        val item = checkoutListing
                        if (method != "PayPal") {
                            message = "$method payments are not connected yet."
                        } else if (item?.id.isNullOrBlank()) {
                            message = "This sample listing cannot be purchased. Choose a live listing published by a seller."
                        } else if (!signedIn) {
                            message = "Sign in before paying."
                            showAccount = true
                        } else {
                            authBusy = true
                            scope.launch {
                                try {
                                    val payment = MarketplaceBackend.createPayPalOrder(item!!.id!!)
                                    context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(payment.approvalUrl)))
                                    message = "Continue securely with PayPal. Return to SIDEHUSTLE UK after approving."
                                } catch (e: Exception) {
                                    message = "Could not start PayPal checkout: ${e.message ?: "please try again"}"
                                } finally { authBusy = false }
                            }
                        }
                    })
                    selected != null -> ListingDetail(
                        selected!!,
                        (selected!!.id ?: selected!!.title) in saved,
                        {
                            val item = selected!!
                            val key = item.id ?: item.title
                            val shouldSave = key !in saved
                            if (!signedIn || item.id.isNullOrBlank()) {
                                message = if (!signedIn) "Sign in to save listings to your account." else "This preview listing cannot be saved."
                                if (!signedIn) showAccount = true
                            } else {
                                saved = if (shouldSave) saved + key else saved - key
                                scope.launch {
                                    try { MarketplaceBackend.setFavourite(item.id!!, shouldSave) }
                                    catch (e: Exception) {
                                        saved = if (shouldSave) saved - key else saved + key
                                        message = "Could not update saved listing: ${e.message ?: "please try again"}"
                                    }
                                }
                            }
                        },
                        {
                            val item = selected!!
                            if (!signedIn) {
                                message = "Sign in to message this seller."
                                showAccount = true
                            } else if (item.id.isNullOrBlank()) {
                                message = "This listing is not connected to a seller account yet."
                            } else {
                                authBusy = true
                                scope.launch {
                                    try {
                                        activeConversationId = MarketplaceBackend.startListingConversation(item.id!!)
                                        conversations = MarketplaceBackend.loadConversations()
                                        selected = null
                                        tab = 3
                                        message = "Conversation opened. You can message the seller here."
                                    } catch (e: Exception) {
                                        message = "Could not open conversation: ${e.message ?: "please try again"}"
                                    } finally { authBusy = false }
                                }
                            }
                        },
                        { cashPence, offerText ->
                            val item = selected!!
                            if (!signedIn) { showAccount = true; message = "Sign in to make a trade offer." }
                            else if (item.id.isNullOrBlank() || item.sellerId.isNullOrBlank()) message = "This listing is missing seller details."
                            else {
                                authBusy = true
                                scope.launch {
                                    try {
                                        MarketplaceBackend.createTradeOffer(item.id!!, item.sellerId!!, cashPence, offerText)
                                        message = "Your trade offer has been sent to the seller."
                                    } catch (e: Exception) { message = "Could not send trade offer: ${e.message ?: "please retry"}" }
                                    finally { authBusy = false }
                                }
                            }
                        },
                        { requestText ->
                            val item = selected!!
                            if (!signedIn) { showAccount = true; message = "Sign in to request a service." }
                            else if (item.id.isNullOrBlank() || item.sellerId.isNullOrBlank()) message = "This service listing is missing provider details."
                            else {
                                authBusy = true
                                scope.launch {
                                    try {
                                        MarketplaceBackend.requestServiceBooking(item.id!!, item.sellerId!!, requestText)
                                        message = "Your service request has been sent to the provider."
                                    } catch (e: Exception) { message = "Could not request this service: ${e.message ?: "please retry"}" }
                                    finally { authBusy = false }
                                }
                            }
                        },
                        { checkoutListing = selected },
                        { selected = null }
                    )
                    activeConversationId != null -> ConversationScreen(
                        conversationId = activeConversationId!!,
                        messages = conversationMessages,
                        currentUserId = currentUserId,
                        onBack = { activeConversationId = null },
                        onSend = { body ->
                            scope.launch {
                                try {
                                    MarketplaceBackend.sendMessage(activeConversationId!!, body)
                                    conversationMessages = MarketplaceBackend.loadMessages(activeConversationId!!)
                                    conversations = MarketplaceBackend.loadConversations()
                                } catch (e: Exception) { message = "Message not sent: ${e.message ?: "please retry"}" }
                            }
                        }
                    )
                    else -> when (tab) {
                        0 -> HomeScreen(listings, query, { query = it }, { selected = it }, { tab = 1 }, { showPost = true }, locationLabel, locateUser)
                        1 -> ExploreScreen(
                            listings, query, { query = it }, category, { category = it },
                            onOpen = { selected = it },
                            showMap = showMap,
                            onToggleMap = { showMap = it },
                            locationLabel = locationLabel,
                            pins = nearbyPins,
                            currentCoordinates = currentCoordinates,
                            hasLocationPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED,
                            onRequestLocation = locateUser,
                            onPinSelected = { id -> listings.firstOrNull { it.id == id }?.let { selected = it } }
                        )
                        2 -> PostListingScreen(onCancel = { tab = 0 }, currentLocationReady = currentCoordinates != null, onGetCurrentLocation = locateUser, onPublish = { title, cat, price, location, desc, service, trade, imageUris, showApproximateOnMap ->
                            if (!signedIn) { showAccount = true; message = "Sign in or create an account to publish." }
                            else {
                                authBusy = true
                                scope.launch {
                                    try {
                                        val id = MarketplaceBackend.publishListing(title, desc, cat, service, price, location, trade)
                                    if (showApproximateOnMap) {
                                        val coords = currentCoordinates
                                        if (coords != null) MarketplaceBackend.savePrivateListingLocation(id, coords.first, coords.second)
                                    }
                                        imageUris.forEachIndexed { index, uri ->
                                            val path = MarketplaceBackend.uploadListingPhoto(context, id, android.net.Uri.parse(uri))
                                            MarketplaceBackend.attachListingPhoto(id, path, index)
                                        }
                                        refreshRemoteListings()
                                        tab = 1
                                        message = if (showApproximateOnMap && currentCoordinates == null) "Listing published. Use your location in Explore first, then edit the listing location to add its map pin." else "Listing published to the shared marketplace."
                                    } catch (e: Exception) { message = "Could not publish listing: ${e.message ?: "please try again"}" }
                                    finally { authBusy = false }
                                }
                            }
                        })
                        3 -> InboxScreen(conversations, listings, onOpen = { activeConversationId = it })
                        4 -> SavedScreen(listings.filter { (it.id ?: it.title) in saved }, { selected = it })
                        else -> ProfileScreen(
                            signedIn, name, email, saved.size, listings.count { it.seller == name },
                            onAccount = { showAccount = true },
                            onListings = { tab = 1; category = "All" },
                            onSaved = { tab = 4 },
                            onOrders = { showActivity = true; scope.launch { try { refreshAccountData() } catch (e: Exception) { message = e.message ?: "Could not load orders" } } },
                            onActivity = { showActivity = true; scope.launch { try { refreshAccountData() } catch (e: Exception) { message = e.message ?: "Could not load requests" } } },
                            onConnectPayPal = {
                            if (!signedIn) { showAccount = true; message = "Sign in before connecting your seller account." }
                            else {
                                authBusy = true
                                scope.launch {
                                    try {
                                        val url = MarketplaceBackend.startPayPalSellerOnboarding()
                                        context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                                        message = "Complete PayPal seller onboarding, then return to SIDEHUSTLE UK."
                                    } catch (e: Exception) { message = "Could not start PayPal seller setup: ${e.message ?: "please try again"}" }
                                    finally { authBusy = false }
                                }
                            }
                        })
                    }
                }
                }
                if (message.isNotBlank()) {
                    Surface(color = Panel, modifier = Modifier.fillMaxWidth().sideHustleClickable { message = "" }) {
                        Text(message + "  ·  Tap to dismiss", color = Lime, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 5.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("✦  A K I L  ✦", color = Color(0xFF9A7947), fontFamily = FontFamily.Serif,
                        fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
      }
    }
}

@Composable
private fun HomeScreen(listings: List<Listing>, query: String, onQuery: (String) -> Unit, onOpen: (Listing) -> Unit, onExplore: () -> Unit, onSell: () -> Unit, locationLabel: String, onLocate: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        item {
            Text("Buy, sell, trade & earn.", fontSize = 27.sp, fontWeight = FontWeight.Bold, lineHeight = 32.sp)
            Text("Find great local deals or turn your skills into income.", color = Muted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), placeholder = { Text("Search items, services and more") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTile("Buy & sell", Icons.Default.ShoppingBag, Modifier.weight(1f), onExplore)
                ActionTile("Offer a service", Icons.Default.Handyman, Modifier.weight(1f), onExplore)
                ActionTile("Post an ad", Icons.Default.AddCircle, Modifier.weight(1f), onSell)
            }
        }
        item { SectionHeading("Browse categories", "SEE ALL", onExplore) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { listOf("Electronics", "Home & Garden", "Gaming").forEach { CategoryPill(it, onExplore) } }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { listOf("Services", "Fashion", "Vehicles").forEach { CategoryPill(it, onExplore) } }
            }
        }
        item { SectionHeading("Popular near you", "EXPLORE", onExplore) }
        if (listings.isEmpty()) {
            item {
                Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Storefront, null, tint = Lime, modifier = Modifier.size(34.dp))
                        Text("Be one of the first sellers", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("There are no live listings yet. Post the first item, trade or service and help start the marketplace.", color = Muted, fontSize = 12.sp)
                        Button(onClick = onSell, modifier = Modifier.fillMaxWidth()) { Text("Create the first listing") }
                    }
                }
            }
        } else {
            items(listings.take(5)) { ListingCard(it, onOpen) }
        }
        item { Text("Only genuine listings published by members appear here.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 12.dp)) }
    }
}

@Composable
private fun ExploreScreen(
    listings: List<Listing>,
    query: String,
    onQuery: (String) -> Unit,
    category: String,
    onCategory: (String) -> Unit,
    onOpen: (Listing) -> Unit,
    showMap: Boolean,
    onToggleMap: (Boolean) -> Unit,
    locationLabel: String,
    pins: List<MarketplaceBackend.NearbyMapPin>,
    currentCoordinates: Pair<Double, Double>?,
    hasLocationPermission: Boolean,
    onRequestLocation: () -> Unit,
    onPinSelected: (String) -> Unit
) {
    val categories = listOf("All", "Buy & Sell", "Trading", "Services", "Electronics", "Home & Garden", "Gaming", "Tutoring", "Fashion", "Vehicles")
    val filtered = listings.filter {
        (category == "All" || (category == "Trading" && it.isTrade) || (category == "Services" && it.service) || (category == "Buy & Sell" && !it.service && !it.isTrade) || it.category.contains(category, true)) &&
        (query.isBlank() || it.title.contains(query, true) || it.category.contains(query, true) || it.location.contains(query, true))
    }
    LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Explore marketplace", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Items, local services and side hustles.", color = Muted, modifier = Modifier.padding(bottom = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = showMap, onClick = { onToggleMap(true) }, label = { Text("Map") }, leadingIcon = { Icon(Icons.Default.Map, null) })
                FilterChip(selected = !showMap, onClick = { onToggleMap(false) }, label = { Text("List") }, leadingIcon = { Icon(Icons.Default.ViewList, null) })
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onRequestLocation) { Icon(Icons.Default.MyLocation, null); Spacer(Modifier.width(4.dp)); Text("Near me") }
            }
            Text(locationLabel, color = Muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))
            if (showMap) {
                NearbyListingsMap(
                    pins = pins,
                    listings = listings,
                    currentCoordinates = currentCoordinates,
                    hasLocationPermission = hasLocationPermission,
                    onPinSelected = onPinSelected,
                    onRequestLocation = onRequestLocation
                )
            }
            OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), placeholder = { Text("What are you looking for?") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.take(4).forEach { FilterChip(selected = category == it, onClick = { onCategory(it) }, label = { Text(it, fontSize = 10.sp) }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.drop(4).forEach { FilterChip(selected = category == it, onClick = { onCategory(it) }, label = { Text(it, fontSize = 10.sp) }) }
            }
            Text("${filtered.size} listings", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
        items(filtered) { ListingCard(it, onOpen) }
        if (filtered.isEmpty()) item { Text("No matches yet. Try another search or category.", color = Muted, modifier = Modifier.padding(20.dp)) }
    }
}

@Composable
private fun NearbyListingsMap(
    pins: List<MarketplaceBackend.NearbyMapPin>,
    listings: List<Listing>,
    currentCoordinates: Pair<Double, Double>?,
    hasLocationPermission: Boolean,
    onPinSelected: (String) -> Unit,
    onRequestLocation: () -> Unit
) {
    if (BuildConfig.MAPS_API_KEY == "YOUR_GOOGLE_MAPS_API_KEY" || BuildConfig.MAPS_API_KEY.isBlank()) {
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Map, null, tint = Lime, modifier = Modifier.size(32.dp))
                Text("Google Maps is connected to the app code", fontWeight = FontWeight.Bold)
                Text("The map needs your restricted Google Maps API key before it can display. Add it to the GitHub Actions secret GOOGLE_MAPS_API_KEY.", color = Muted, fontSize = 12.sp)
            }
        }
        return
    }
    val fallback = LatLng(51.5072, -0.1276)
    val center = currentCoordinates?.let { LatLng(it.first, it.second) } ?: fallback
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(center, if (currentCoordinates == null) 10f else 12f)
    }
    LaunchedEffect(currentCoordinates) {
        if (currentCoordinates != null) {
            cameraPositionState.position = CameraPosition.fromLatLngZoom(center, 12f)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GoogleMap(
            modifier = Modifier.fillMaxWidth().height(330.dp),
            cameraPositionState = cameraPositionState,
            properties = MapProperties(isMyLocationEnabled = hasLocationPermission),
            uiSettings = MapUiSettings(myLocationButtonEnabled = false, zoomControlsEnabled = true)
        ) {
            pins.filter { pin -> listings.any { listing -> listing.id == pin.listingId } }.forEach { pin ->
                Marker(
                    state = MarkerState(position = LatLng(pin.latitude, pin.longitude)),
                    title = "Approximate listing area",
                    snippet = "About ${String.format("%.1f", pin.approximateDistanceMiles)} miles away",
                    onClick = {
                        onPinSelected(pin.listingId)
                        true
                    }
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${pins.size} nearby map pins · locations are blurred for privacy", color = Muted, fontSize = 10.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onRequestLocation) { Icon(Icons.Default.MyLocation, null); Text("Re-centre") }
        }
        if (pins.isEmpty()) {
            Text(
                if (currentCoordinates == null) "Allow location access to find listings near you." else "No location-enabled listings found nearby yet.",
                color = Muted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun ListingCard(listing: Listing, onOpen: (Listing) -> Unit) {
    Surface(color = Panel, shape = RoundedCornerShape(18.dp), shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth().sideHustleClickable { onOpen(listing) }) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = SoftPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(96.dp)) {
                if (listing.imageUris.firstOrNull() != null || listing.imageUrl.isNotBlank()) AsyncImage(model = listing.imageUris.firstOrNull() ?: listing.imageUrl, contentDescription = listing.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Box(contentAlignment = Alignment.Center) { Icon(if (listing.service) Icons.Default.Handyman else Icons.Default.Inventory2, null, tint = Lime, modifier = Modifier.size(34.dp)) }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (listing.service) "SERVICE" else if (listing.isTrade) "TRADE WANTED" else listing.category.uppercase(), color = Lime, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(listing.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(listing.location, color = Muted, fontSize = 11.sp)
                Text(listing.price, color = Lime, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 3.dp))
            }
            Icon(Icons.Default.ChevronRight, null, tint = Muted)
        }
    }
}

@Composable
private fun ListingDetail(listing: Listing, saved: Boolean, onSave: () -> Unit, onMessage: () -> Unit, onTradeOffer: (Int, String) -> Unit, onBookService: (String) -> Unit, onBuy: () -> Unit, onBack: () -> Unit) {
    var showTradeOffer by remember { mutableStateOf(false) }
    var showBookingRequest by remember { mutableStateOf(false) }
    var cashAdjustment by remember { mutableStateOf("0") }
    var requestMessage by remember { mutableStateOf("") }
    if (showTradeOffer) {
        AlertDialog(
            onDismissRequest = { showTradeOffer = false },
            title = { Text("Make a trade offer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Offer cash on top of your proposed swap, if needed.")
                    OutlinedTextField(cashAdjustment, { cashAdjustment = it }, label = { Text("Cash adjustment (£)") }, singleLine = true)
                    OutlinedTextField(requestMessage, { requestMessage = it }, label = { Text("Describe your offer") }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val pounds = cashAdjustment.toBigDecimalOrNull()
                    val pence = try { (pounds ?: java.math.BigDecimal.ZERO).multiply(java.math.BigDecimal(100)).toInt() } catch (_: Exception) { -1 }
                    if (pence >= 0) { onTradeOffer(pence, requestMessage); showTradeOffer = false }
                }) { Text("Send offer") }
            },
            dismissButton = { TextButton(onClick = { showTradeOffer = false }) { Text("Cancel") } }
        )
    }
    if (showBookingRequest) {
        AlertDialog(
            onDismissRequest = { showBookingRequest = false },
            title = { Text("Request this service") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tell the provider what you need. They can reply to arrange a time and price.")
                    OutlinedTextField(requestMessage, { requestMessage = it }, label = { Text("Your request") }, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = { onBookService(requestMessage); showBookingRequest = false }) { Text("Send request") }
            },
            dismissButton = { TextButton(onClick = { showBookingRequest = false }) { Text("Cancel") } }
        )
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Text("‹  Back", color = Lime, modifier = Modifier.sideHustleClickable { onBack() }.padding(vertical = 10.dp))
        Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().height(220.dp)) {
            if (listing.imageUris.firstOrNull() != null || listing.imageUrl.isNotBlank()) AsyncImage(model = listing.imageUris.firstOrNull() ?: listing.imageUrl, contentDescription = listing.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Box(contentAlignment = Alignment.Center) { Icon(if (listing.service) Icons.Default.Handyman else Icons.Default.Inventory2, null, tint = Lime, modifier = Modifier.size(70.dp)) }
        }
        if (listing.imageUris.size > 1) Text("${listing.imageUris.size} photos uploaded", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        Text(listing.title, fontSize = 25.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        Text(listing.price, color = Lime, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(listing.location, color = Muted, modifier = Modifier.padding(top = 4.dp))
        HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Panel)
        Text("About this listing", fontWeight = FontWeight.Bold)
        Text(listing.description, color = Muted, modifier = Modifier.padding(top = 5.dp))
        Text("Listed by", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
        Text(listing.seller, color = Muted)
        Row(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            OutlinedButton(onClick = onSave, modifier = Modifier.weight(1f)) { Icon(if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, null); Spacer(Modifier.width(5.dp)); Text(if (saved) "Saved" else "Save") }
            Button(onClick = onMessage, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Chat, null); Spacer(Modifier.width(5.dp)); Text("Message") }
        }
        when {
            listing.isTrade -> Button(onClick = { requestMessage = ""; cashAdjustment = "0"; showTradeOffer = true }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Icon(Icons.Default.SwapHoriz, null); Spacer(Modifier.width(8.dp)); Text("Make a trade offer")
            }
            listing.service -> Button(onClick = { requestMessage = ""; showBookingRequest = true }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Icon(Icons.Default.EventAvailable, null); Spacer(Modifier.width(8.dp)); Text("Request this service")
            }
            else -> {
                Button(onClick = onBuy, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) { Icon(Icons.Default.Lock, null); Spacer(Modifier.width(8.dp)); Text("Buy now") }
                Text("PayPal checkout requires the seller to have a connected and activated PayPal payout account.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}


@Composable
private fun CheckoutScreen(listing: Listing, onBack: () -> Unit, onContinue: (String) -> Unit) {
    var method by remember { mutableStateOf("PayPal") }
    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        item {
            Text("Checkout", fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text("Review your purchase and choose how to pay.", color = Muted)
            Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(15.dp)) {
                    Text(listing.title, fontWeight = FontWeight.Bold)
                    Text(listing.price, color = Lime, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(listing.location, color = Muted, fontSize = 12.sp)
                }
            }
            Text("PAYMENT METHOD", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Surface(color = Panel, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth().sideHustleClickable { method = "PayPal" }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AccountBalanceWallet, null, tint = Lime)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) { Text("PayPal", fontWeight = FontWeight.Bold); Text("Pay using your PayPal account", color = Muted, fontSize = 11.sp) }
                    RadioButton(selected = method == "PayPal", onClick = { method = "PayPal" })
                }
            }
            Surface(color = Panel, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth().sideHustleClickable { method = "Card" }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CreditCard, null, tint = Lime)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) { Text("Debit or credit card", fontWeight = FontWeight.Bold); Text("Visa, Mastercard and supported cards", color = Muted, fontSize = 11.sp) }
                    RadioButton(selected = method == "Card", onClick = { method = "Card" })
                }
            }
            Button(onClick = { onContinue(method) }, modifier = Modifier.fillMaxWidth()) { Text("Continue with $method") }
            Text("You will approve payment securely on PayPal. The app confirms the order with the server after you return.", color = Muted, fontSize = 11.sp)
            TextButton(onClick = onBack) { Text("Back to listing") }
        }
    }
}

@Composable
private fun PostListingScreen(busy: Boolean = false, onCancel: () -> Unit, currentLocationReady: Boolean = false, onGetCurrentLocation: () -> Unit = {}, onPublish: (String, String, String, String, String, Boolean, Boolean, List<String>, Boolean) -> Unit) {
    var title by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Electronics") }
    var service by remember { mutableStateOf(false) }
    var trade by remember { mutableStateOf(false) }
    var selectedPhotos by remember { mutableStateOf<List<String>>(emptyList()) }
    var showApproximateOnMap by remember { mutableStateOf(false) }
    val photoPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris -> selectedPhotos = uris.map { it.toString() } }
    LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        item {
            Text("Create a listing", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Advertise an item, service or skill.", color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                FilterChip(selected = !service && !trade, onClick = { service = false; trade = false; category = "Electronics" }, label = { Text("Sell an item") })
                FilterChip(selected = trade, onClick = { service = false; trade = true; category = "Trading" }, label = { Text("Offer a trade") })
                FilterChip(selected = service, onClick = { service = true; trade = false; category = "Services" }, label = { Text("Offer a service") })
            }
            Text("TITLE", color = Muted, fontSize = 10.sp)
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), placeholder = { Text("What are you selling or offering?") })
            Text("CATEGORY", color = Muted, fontSize = 10.sp)
            var expanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(category); Spacer(Modifier.weight(1f)); Icon(Icons.Default.ArrowDropDown, null) }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    (if (service) listOf("Services", "Home services", "Garden services", "Tutoring", "Beauty", "Creative & digital", "Other services") else if (trade) listOf("Trading", "Electronics", "Home & Garden", "Gaming", "Fashion", "Vehicles", "Sports & leisure", "Other") else listOf("Electronics", "Home & Garden", "Gaming", "Fashion", "Vehicles", "Sports & leisure", "Other")).forEach {
                        DropdownMenuItem(text = { Text(it) }, onClick = { category = it; expanded = false })
                    }
                }
            }
            Text(if (service) "PRICE / RATE" else if (trade) "WHAT WOULD YOU ACCEPT IN EXCHANGE?" else "PRICE", color = Muted, fontSize = 10.sp)
            OutlinedTextField(price, { price = it }, Modifier.fillMaxWidth(), placeholder = { Text(if (service) "e.g. From £25 or £20/hour" else if (trade) "e.g. Swap for a gaming laptop or similar value" else "e.g. £50 or Open to offers") })
            Text("LOCATION", color = Muted, fontSize = 10.sp)
            OutlinedTextField(location, { location = it }, Modifier.fillMaxWidth(), placeholder = { Text("Town or postcode area") })
            Surface(color = SoftPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = showApproximateOnMap, onCheckedChange = { showApproximateOnMap = it })
                        Column(Modifier.weight(1f)) {
                            Text("Show approximate area on map", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("Your exact address and coordinates are never shown publicly.", color = Muted, fontSize = 11.sp)
                        }
                    }
                    if (showApproximateOnMap) {
                        OutlinedButton(onClick = onGetCurrentLocation, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.MyLocation, null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (currentLocationReady) "Location ready · update my area" else "Use my current area")
                        }
                        Text(if (currentLocationReady) "Your listing will appear at a blurred point near your area." else "Get your location before publishing to add a map pin. Your exact address stays private.", color = Muted, fontSize = 11.sp)
                    }
                }
            }
            Text("PHOTOS", color = Muted, fontSize = 10.sp)
            Text("Add up to 8 clear photos of your item, work or service.", color = Muted, fontSize = 11.sp)
            OutlinedButton(onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (selectedPhotos.isEmpty()) "Choose photos from your phone" else "Add / replace photos (${selectedPhotos.size}/8)")
            }
            if (selectedPhotos.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(selectedPhotos) { photo ->
                        Surface(shape = RoundedCornerShape(12.dp), color = SoftPanel, modifier = Modifier.size(88.dp).sideHustleClickable { selectedPhotos = selectedPhotos - photo }) {
                            Box {
                                AsyncImage(model = photo, contentDescription = "Selected listing photo", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                Surface(color = Color.Black.copy(alpha = 0.65f), shape = RoundedCornerShape(20.dp), modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp).clickable { selectedPhotos = selectedPhotos - photo }) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove photo", tint = Color.White, modifier = Modifier.padding(4.dp))
                                }
                            }
                        }
                    }
                }
                Text("Tap a photo’s × to remove it.", color = Muted, fontSize = 10.sp)
            }
            Text("DESCRIPTION", color = Muted, fontSize = 10.sp)
            OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth().height(120.dp), placeholder = { Text("Describe condition, details, availability or what is included…") })
            Text("Your selected photos are uploaded to secure SideHustle storage when you publish.", color = Muted, fontSize = 11.sp)
            Button(onClick = { if (title.isNotBlank() && price.isNotBlank() && location.isNotBlank()) onPublish(title, category, price, location, description, service, trade, selectedPhotos, showApproximateOnMap) }, enabled = !busy && title.isNotBlank() && price.isNotBlank() && location.isNotBlank() && (!showApproximateOnMap || currentLocationReady), modifier = Modifier.fillMaxWidth()) {
                if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                else Text("Publish listing")
            }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun SavedScreen(listings: List<Listing>, onOpen: (Listing) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Saved listings", fontSize = 27.sp, fontWeight = FontWeight.Bold); Text("Your shortlist of items and services.", color = Muted) }
        if (listings.isEmpty()) item { Text("Nothing saved yet. Tap the bookmark on a listing to keep it here.", color = Muted, modifier = Modifier.padding(20.dp)) }
        items(listings) { ListingCard(it, onOpen) }
    }
}

@Composable
private fun InboxScreen(
    conversations: List<MarketplaceBackend.ConversationRecord>,
    listings: List<Listing>,
    onOpen: (String) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Messages", fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text("Your buyer and seller conversations.", color = Muted)
        }
        if (conversations.isEmpty()) item {
            Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.MarkChatUnread, null, tint = Lime, modifier = Modifier.size(38.dp))
                    Text("No conversations yet", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    Text("Open a live listing and tap Message to contact its seller.", color = Muted, fontSize = 12.sp)
                }
            }
        }
        items(conversations, key = { it.id }) { conversation ->
            val listing = listings.firstOrNull { it.id == conversation.listingId }
            Surface(color = Panel, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth().sideHustleClickable { onOpen(conversation.id) }) {
                Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = SoftPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.ChatBubbleOutline, null, tint = Lime, modifier = Modifier.padding(10.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(listing?.title ?: "Marketplace conversation", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("Tap to open conversation", color = Muted, fontSize = 11.sp)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = Muted)
                }
            }
        }
    }
}

@Composable
private fun ConversationScreen(
    conversationId: String,
    messages: List<MarketplaceBackend.MessageRecord>,
    currentUserId: String?,
    onBack: () -> Unit,
    onSend: (String) -> Unit
) {
    var draft by remember(conversationId) { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("‹  Messages", color = Lime, modifier = Modifier.sideHustleClickable { onBack() }.padding(vertical = 10.dp))
            Spacer(Modifier.weight(1f))
            Text("LIVE CHAT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Text("Marketplace conversation", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Keep payments and personal details safe. Never share passwords or verification codes.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 8.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (messages.isEmpty()) item { Text("Say hello to start the conversation.", color = Muted, modifier = Modifier.padding(12.dp)) }
            items(messages, key = { it.id ?: "${it.conversationId}-${it.createdAt}-${it.body}" }) { item ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (item.senderId == currentUserId) Arrangement.End else Arrangement.Start) {
                    Surface(
                        color = if (item.senderId == currentUserId) Color(0xFFE2F3E8) else Panel,
                        shape = RoundedCornerShape(15.dp),
                        modifier = Modifier.widthIn(max = 290.dp)
                    ) {
                        Text(item.body, modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp), color = MainText)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 2000) draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Write a message…") },
                maxLines = 4
            )
            IconButton(onClick = {
                val body = draft.trim()
                if (body.isNotBlank()) { onSend(body); draft = "" }
            }, enabled = draft.isNotBlank()) {
                Icon(Icons.Default.Send, contentDescription = "Send message", tint = Lime)
            }
        }
    }
}

@Composable
private fun NotificationScreen(
    notifications: List<MarketplaceBackend.NotificationRecord>,
    onBack: () -> Unit,
    onRead: (String) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Notifications", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Messages, trade offers and service requests.", color = Muted)
            Text("‹  Back", color = Lime, modifier = Modifier.sideHustleClickable { onBack() }.padding(top = 8.dp))
        }
        if (notifications.isEmpty()) item { Text("You are all caught up. New activity will appear here.", color = Muted, modifier = Modifier.padding(18.dp)) }
        items(notifications, key = { it.id }) { notification ->
            Surface(
                color = if (notification.readAt == null) Color(0xFFEAF5EE) else Panel,
                shape = RoundedCornerShape(15.dp),
                modifier = Modifier.fillMaxWidth().sideHustleClickable { if (notification.readAt == null) onRead(notification.id) }
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(notification.title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (notification.readAt == null) Surface(color = Lime, shape = RoundedCornerShape(50.dp), modifier = Modifier.size(8.dp)) {}
                    }
                    if (notification.body.isNotBlank()) Text(notification.body, color = Muted, fontSize = 12.sp)
                    Text(notification.kind.replace('_', ' '), color = Muted, fontSize = 10.sp)
                }
            }
        }
    }
}
@Composable
private fun ActivityScreen(
    tradeOffers: List<MarketplaceBackend.TradeOfferView>,
    serviceBookings: List<MarketplaceBackend.ServiceBookingView>,
    orders: List<MarketplaceBackend.OrderView>,
    listings: List<Listing>,
    currentUserId: String?,
    onBack: () -> Unit,
    onTradeResponse: (String, String) -> Unit,
    onBookingResponse: (String, String) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Offers & bookings", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Manage requests you have sent or received.", color = Muted)
            Text("‹  Back to account", color = Lime, modifier = Modifier.sideHustleClickable { onBack() }.padding(top = 8.dp))
        }
        item { Text("ORDERS", color = Muted, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
        if (orders.isEmpty()) item { Text("No purchases or sales yet.", color = Muted, fontSize = 12.sp) }
        items(orders, key = { "order-${it.id}" }) { order ->
            Surface(color = Panel, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(order.listingTitle, fontWeight = FontWeight.Bold)
                    Text("£" + "%.2f".format(order.amountPence / 100.0), color = Lime, fontWeight = FontWeight.Bold)
                    Text("Order: ${order.status.replace('_', ' ')}", color = Muted, fontSize = 12.sp)
                    Text("Delivery: ${order.deliveryStatus.replace('_', ' ')}", color = Muted, fontSize = 11.sp)
                }
            }
        }
        item { Text("TRADE OFFERS", color = Muted, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
        if (tradeOffers.isEmpty()) item { Text("No trade offers yet.", color = Muted, fontSize = 12.sp) }
        items(tradeOffers, key = { "trade-${it.id}" }) { offer ->
            val listing = listings.firstOrNull { it.id == offer.listingId }
            val isOwner = offer.ownerId == currentUserId
            Surface(color = Panel, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(listing?.title ?: "Trade listing", fontWeight = FontWeight.Bold)
                    Text(if (isOwner) "Offer received" else "Offer sent", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(offer.message.ifBlank { "No message included." }, color = Muted, fontSize = 12.sp)
                    if (offer.cashAdjustmentPence > 0) Text("Cash adjustment: £" + "%.2f".format(offer.cashAdjustmentPence / 100.0), fontWeight = FontWeight.SemiBold)
                    Text("Status: ${offer.status}", color = Muted, fontSize = 11.sp)
                    if (offer.status == "pending") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isOwner) {
                                Button(onClick = { onTradeResponse(offer.id, "accepted") }) { Text("Accept") }
                                OutlinedButton(onClick = { onTradeResponse(offer.id, "declined") }) { Text("Decline") }
                            } else OutlinedButton(onClick = { onTradeResponse(offer.id, "withdrawn") }) { Text("Withdraw offer") }
                        }
                    }
                }
            }
        }
        item { Text("SERVICE REQUESTS", color = Muted, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp)) }
        if (serviceBookings.isEmpty()) item { Text("No service requests yet.", color = Muted, fontSize = 12.sp) }
        items(serviceBookings, key = { "booking-${it.id}" }) { booking ->
            val listing = listings.firstOrNull { it.id == booking.listingId }
            val isProvider = booking.providerId == currentUserId
            Surface(color = Panel, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(listing?.title ?: "Service booking", fontWeight = FontWeight.Bold)
                    Text(if (isProvider) "Customer request" else "Your request", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(booking.customerMessage.ifBlank { "No details supplied." }, color = Muted, fontSize = 12.sp)
                    Text("Status: ${booking.status}", color = Muted, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isProvider && booking.status == "requested") {
                            Button(onClick = { onBookingResponse(booking.id, "accepted") }) { Text("Accept") }
                            OutlinedButton(onClick = { onBookingResponse(booking.id, "declined") }) { Text("Decline") }
                        } else if (isProvider && booking.status == "accepted") {
                            Button(onClick = { onBookingResponse(booking.id, "completed") }) { Text("Mark complete") }
                        } else if (!isProvider && booking.status in setOf("requested", "accepted")) {
                            OutlinedButton(onClick = { onBookingResponse(booking.id, "cancelled") }) { Text("Cancel request") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileScreen(signedIn: Boolean, name: String, email: String, savedCount: Int, listingCount: Int, onAccount: () -> Unit, onListings: () -> Unit, onSaved: () -> Unit, onOrders: () -> Unit, onActivity: () -> Unit, onConnectPayPal: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text("Your account", fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Surface(color = Panel, shape = RoundedCornerShape(20.dp), shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Icon(Icons.Default.AccountCircle, null, tint = Lime, modifier = Modifier.size(48.dp))
                Text(if (signedIn) name.ifBlank { "Your profile" } else "Welcome to SIDEHUSTLE UK", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                Text(if (signedIn) email else "Create a personal profile to manage your buying and selling.", color = Muted, fontSize = 12.sp)
                Button(onClick = onAccount, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(if (signedIn) "Edit profile" else "Create account / Sign in") }
            }
        }
        ProfileRow("My listings", "$listingCount listings", Icons.Default.Inventory, onListings)
        ProfileRow("Saved items", "$savedCount saved", Icons.Default.Favorite, onSaved)
        ProfileRow("Purchases & orders", "Order history", Icons.Default.ReceiptLong, onOrders)
        ProfileRow("Offers & bookings", "Manage trade offers and service requests", Icons.Default.Handyman, onActivity)
        ProfileRow("Connect PayPal", "Set up seller payments and payouts", Icons.Default.AccountBalanceWallet, onConnectPayPal)
        ProfileRow("Seller profile", "Services, ratings and reviews", Icons.Default.Storefront, {})
        Text("Messaging, saved listings, trade requests, service bookings and order history are connected. Payment activation depends on provider approval.", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun EmailConfirmationScreen(
    email: String,
    busy: Boolean,
    onResend: () -> Unit,
    onBackToSignIn: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = Color(0xFFE8F4EC),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.size(88.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MarkEmailRead, contentDescription = null, tint = Lime, modifier = Modifier.size(42.dp))
            }
        }
        Text("Check your email", fontSize = 27.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 22.dp))
        Text(
            "We've requested a confirmation link for",
            color = Muted,
            modifier = Modifier.padding(top = 10.dp)
        )
        Text(email, color = MainText, fontWeight = FontWeight.SemiBold)
        Text(
            "Open the email on this device and tap Confirm email. SIDEHUSTLE UK will reopen automatically and finish setting up your account.",
            color = Muted,
            modifier = Modifier.padding(top = 14.dp)
        )
        Surface(
            color = Panel,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 22.dp)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Still waiting?", fontWeight = FontWeight.SemiBold)
                Text("Check Spam or Promotions, make sure the address is correct, then request another email.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                Text("If you have already confirmed this address, choose Back to sign in. You do not need to register again.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
        Button(onClick = onResend, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 22.dp)) {
            if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else Text("Resend confirmation email")
        }
        TextButton(onClick = onBackToSignIn, enabled = !busy) { Text("Back to sign in") }
    }
}


@Composable
private fun PasswordResetScreen(busy: Boolean, onSave: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.LockReset, null, tint = Lime, modifier = Modifier.size(52.dp))
        Text("Reset your SIDEHUSTLE UK account", fontSize = 25.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
        Text("Choose a new password to get back into your account.", color = Muted, modifier = Modifier.padding(vertical = 10.dp))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("New password") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
        OutlinedTextField(confirm, { confirm = it }, Modifier.fillMaxWidth(), label = { Text("Confirm new password") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
        if (confirm.isNotEmpty() && password != confirm) Text("The passwords do not match.", color = Color(0xFFB3261E), fontSize = 12.sp)
        Button(onClick = { onSave(password) }, enabled = !busy && password.length >= 8 && password == confirm, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
            if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else Text("Save new password")
        }
    }
}

@Composable
private fun AccountScreen(
    name: String, onName: (String) -> Unit, email: String, onEmail: (String) -> Unit,
    busy: Boolean, onSignIn: (String) -> Unit, onCreate: (String) -> Unit,
    onForgotPassword: () -> Unit, onSignOut: () -> Unit, onCancel: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var createMode by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Your SIDEHUSTLE account", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Sign in to publish listings and see the shared marketplace.", color = Muted)
        if (createMode) OutlinedTextField(name, onName, Modifier.fillMaxWidth(), label = { Text("Display name") }, singleLine = true)
        OutlinedTextField(email, onEmail, Modifier.fillMaxWidth(), label = { Text("Email address") }, singleLine = true)
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = createMode, onCheckedChange = { createMode = it })
            Text("Create a new account")
        }
        Button(
            onClick = { if (createMode) onCreate(password) else onSignIn(password) },
            enabled = !busy && email.contains("@") && password.length >= (if (createMode) 8 else 6) && (!createMode || name.isNotBlank()),
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "Please wait…" else if (createMode) "Create account" else "Sign in") }
        TextButton(onClick = onForgotPassword, enabled = !busy, modifier = Modifier.align(Alignment.End)) { Text("Forgot password?") }
        if (createMode) TextButton(onClick = { createMode = false }, enabled = !busy) { Text("Already have an account? Sign in") }
        Text("New accounts may require email verification. Use at least 8 characters for your password.", color = Muted, fontSize = 11.sp)
        OutlinedButton(onClick = onSignOut, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Sign out") }
        TextButton(onClick = onCancel) { Text("Cancel") }
    }
}

@Composable
private fun ActionTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), shadowElevation = 2.dp, modifier = modifier.sideHustleClickable { onClick() }) {
        Column(Modifier.padding(vertical = 14.dp, horizontal = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = Lime, modifier = Modifier.size(24.dp))
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun CategoryPill(label: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(label, fontSize = 11.sp) }, leadingIcon = { Icon(Icons.Default.Category, null, modifier = Modifier.size(14.dp)) })
}

@Composable
private fun SectionHeading(title: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(action, color = Lime, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onClick() })
    }
}

@Composable
private fun ProfileRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Lime)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Muted, fontSize = 11.sp)
            }
            Icon(Icons.Default.ChevronRight, null, tint = Muted)
        }
    }
}


@Suppress("MissingPermission")
private suspend fun requestCurrentCoordinates(context: Context): Pair<Double, Double>? =
    suspendCancellableCoroutine { continuation ->
        val cancellation = CancellationTokenSource()
        continuation.invokeOnCancellation { cancellation.cancel() }
        try {
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancellation.token)
                .addOnSuccessListener { location ->
                    if (continuation.isActive) continuation.resume(location?.let { it.latitude to it.longitude })
                }
                .addOnFailureListener {
                    if (continuation.isActive) continuation.resume(null)
                }
        } catch (_: SecurityException) {
            if (continuation.isActive) continuation.resume(null)
        } catch (_: Exception) {
            if (continuation.isActive) continuation.resume(null)
        }
    }

private fun readApproximateArea(context: Context): String? {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
    val location = providers.firstNotNullOfOrNull { provider ->
        try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null } catch (_: Exception) { null }
    } ?: return null
    return try {
        val geocoder = Geocoder(context)
        @Suppress("DEPRECATION")
        val address = geocoder.getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()
        address?.locality ?: address?.subAdminArea ?: address?.adminArea ?: "Location found"
    } catch (_: Exception) { "Location found" }
}
