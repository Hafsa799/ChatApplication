package com.example.chatapplication.auth

enum class SettingsSubScreen {
    MAIN, SECURITY, PRIVACY, LANGUAGE, THEME, EDIT_PROFILE
}

data class User(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val status: String = "offline",
    val image: String = "",
    val bio: String = "",
    val username: String = "",
    val phone: String = ""
)
