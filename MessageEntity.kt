package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// PERF: this table previously had zero indices. Every message query (loading a chat's history,
// checking delivery status, counting messages) had to scan the ENTIRE messages table row by row
// — fine with a handful of messages, but exactly the kind of thing that turns into a visible
// freeze once a chat (or the whole account) accumulates thousands/millions of rows. SQLite's
// query planner can only use a B-Tree index if one actually exists; these mirror the WHERE/ORDER
// BY clauses used in MessageDao so lookups stay fast no matter how much history piles up.
@Entity(
    tableName = "messages",
    indices = [
        // Matches "WHERE ownerPhone = ? AND chatPartnerPhone = ? ORDER BY ts" — the hot path for
        // opening a chat and paging through its history.
        Index(value = ["ownerPhone", "chatPartnerPhone", "ts"]),
        // Matches "WHERE ownerPhone = ?" (deleteAllMessagesForOwner, getAllMessagesForOwner).
        Index(value = ["ownerPhone"]),
        // Matches "WHERE delivered = 0" (getUndeliveredMessages), which otherwise scans every
        // account's messages on every delivery-retry pass.
        Index(value = ["delivered"])
    ]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val ownerPhone: String, // Normalized phone of the current logged-in account
    val chatPartnerPhone: String, // Keep track of whose chat thread this belongs to
    val fromPhone: String,
    val toPhone: String,
    val text: String,
    val ts: Long, // timestamp in Milliseconds
    val delivered: Boolean,
    val type: String, // "text" or "voice"
    val duration: Double, // duration in seconds (for voice messages)
    val wavBase64: String? = null, // Audio raw base64 data for voice playback
    // All photos sent together in a single "Send" tap share the same groupId (assigned once per
    // send action, see sendMessage()/sendImageMessage()). The chat screen groups photos into one
    // fan/stack ONLY when they share a groupId — never by "sent within N seconds of each other" —
    // so a new photo you send later never visually glues itself onto an earlier, already-delivered
    // photo (or group of photos), no matter how soon after you send it.
    val groupId: String? = null,
    // Reply-quote support (swipe-to-reply). replyToId points at the original message's id;
    // the preview text/sender are captured at reply time so rendering a quoted bubble never
    // needs an extra DB lookup (and still works even if the original message is later deleted).
    val replyToId: String? = null,
    val replyToPreviewText: String? = null,
    val replyToIsMine: Boolean = false,
    // Comma-separated amplitude samples (0-36 range) captured live from the microphone while this
    // voice message was being recorded — lets the sent bubble show the actual loudness contour of
    // this recording instead of a generic repeating pattern. Null for older messages recorded
    // before this existed (those fall back to a deterministic placeholder pattern at render time).
    val waveformData: String? = null,
    // For a message I SENT (fromPhone == ownerPhone): true once the recipient has actually scrolled
    // it into view on their screen and their app reported that back via /mark_read. Drives the
    // single-tick -> double-tick animation. Meaningless/unused for received messages.
    val isRead: Boolean = false,
    // True once this message's text has been changed via the edit feature (shows a small
    // "tahrirlangan" label next to the timestamp, Telegram-style).
    val isEdited: Boolean = false
)
