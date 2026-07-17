package com.example.chatapplication

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage

object SupabaseManager {
    // 🚩 FUTURE UPDATE: Replace these with your actual Supabase details
    private const val SUPABASE_URL = "https://your-project-id.supabase.co"
    private const val SUPABASE_KEY = "your-anon-key"

    val client = createSupabaseClient(
        supabaseUrl = SUPABASE_URL,
        supabaseKey = SUPABASE_KEY
    ) {
        install(Postgrest)
        install(Storage)
    }
}
