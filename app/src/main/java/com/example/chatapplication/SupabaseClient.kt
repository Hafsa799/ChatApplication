package com.example.chatapplication

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage

object SupabaseManager {
    // 🚩 FUTURE UPDATE: Replace these with your actual Supabase details
    private const val SUPABASE_URL = "https://fykxxyzyxetomhqmiqrr.supabase.co"
    private const val SUPABASE_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImZ5a3h4eXp5eGV0b21ocW1pcXJyIiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODQ0MjM4ODMsImV4cCI6MjA5OTk5OTg4M30.hREaknuwwM-9jxzszp7aHPWr6AvJGxQQQ1hiNlvXjAc"

    val client = createSupabaseClient(
        supabaseUrl = SUPABASE_URL,
        supabaseKey = SUPABASE_KEY
    ) {
        install(Postgrest)
        install(Storage)
    }
}
