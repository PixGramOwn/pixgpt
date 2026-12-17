package com.example.data.local

import androidx.room.Entity

@Entity(tableName = "chat_partners", primaryKeys = ["ownerPhone", "phone"])
data class ChatPartnerEntity(
    val ownerPhone: String, // Normalized phone of the current logged-in account
    val phone: String, // Normalized phone of the partner
    val name: String,
    val username: String,
    val avatar: String, // Base64 content or local file path
    val lastMsg: String,
    val unreadCount: Int,
    val online: Boolean = false,
    val lastMsgTimestamp: Long = 0L
)
