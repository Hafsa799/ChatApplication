package com.example.chatapplication.auth

enum class MessageType {
    TEXT, IMAGE, FILE, AUDIO
}

data class Message(
    val messageId: String = "",
    val text: String = "",
    val senderId: String = "",
    val receiverId: String = "",
    val timestamp: Long = 0,
    val isEdited: Boolean = false,
    val deletedFor: List<String> = listOf(),
    val replyTo: String? = null,
    val replyText: String? = null,
    val type: String = "TEXT",
    val fileUrl: String? = null,
    val fileName: String? = null
)
