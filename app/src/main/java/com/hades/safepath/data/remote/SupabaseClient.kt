package com.hades.safepath.data.remote

import com.hades.safepath.BuildConfig
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage

object SupabaseClient {
    val client = createSupabaseClient(
        supabaseUrl = BuildConfig.SUPABASE_URL,
        supabaseKey = BuildConfig.SUPABASE_ANON_KEY
    ) {
        install(Postgrest)
        install(Realtime)
        install(Auth) {
            scheme = com.hades.safepath.auth.AuthDeepLink.SCHEME
            host = com.hades.safepath.auth.AuthDeepLink.HOST
        }
        install(Storage)
    }
}
