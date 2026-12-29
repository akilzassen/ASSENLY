package uk.sidehustle.app

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage

/**
 * Shared Supabase client for authentication, database access and listing-photo storage.
 *
 * The publishable key is designed for use in client applications. Database safety is
 * enforced by the Row Level Security policies installed in Supabase, never by hiding
 * this key. A service-role key must never be placed in this Android application.
 */
object SupabaseProvider {
    val client by lazy {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
        ) {
            install(Auth)
            install(Postgrest)
            install(Storage)
        }
    }
}
