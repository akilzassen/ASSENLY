package uk.sidehustle.app

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage

/**
 * Shared Supabase client for SIDEHUSTLE UK.
 * The publishable key is intended for client applications; access is controlled by RLS.
 * Never put a service-role key in the Android app.
 */
object SideHustleSupabase {
    val client = createSupabaseClient(
        supabaseUrl = BuildConfig.SUPABASE_URL,
        supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    ) {
        install(Auth) {
            scheme = "sidehustleuk"
            host = "auth-callback"
        }
        install(Postgrest)
        install(Storage)
    }
}
