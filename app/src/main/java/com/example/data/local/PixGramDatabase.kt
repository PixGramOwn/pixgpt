package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE ownerPhone = :ownerPhone AND chatPartnerPhone = :partnerPhone ORDER BY ts ASC")
    fun getMessagesForPartner(ownerPhone: String, partnerPhone: String): Flow<List<MessageEntity>>

    // Pagination: only the most recent `limit` messages are loaded (and re-observed) by default —
    // exactly the "don't load a million messages at once" idea from Telegram's architecture. The
    // ViewModel raises `limit` (see loadOlderMessages) when the user scrolls near the top, which
    // re-triggers this Flow with a bigger window instead of ever loading the entire history at once.
    @Query("""
        SELECT * FROM (
            SELECT * FROM messages WHERE ownerPhone = :ownerPhone AND chatPartnerPhone = :partnerPhone
            ORDER BY ts DESC LIMIT :limit
        ) ORDER BY ts ASC
    """)
    fun getRecentMessagesForPartner(ownerPhone: String, partnerPhone: String, limit: Int): Flow<List<MessageEntity>>

    @Query("SELECT COUNT(*) FROM messages WHERE ownerPhone = :ownerPhone AND chatPartnerPhone = :partnerPhone")
    suspend fun getMessageCountForPartner(ownerPhone: String, partnerPhone: String): Int

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getMessageById(id: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Query("UPDATE messages SET delivered = :delivered WHERE id = :id")
    suspend fun updateDeliveryStatus(id: String, delivered: Boolean)

    @Query("SELECT * FROM messages WHERE delivered = 0")
    suspend fun getUndeliveredMessages(): List<MessageEntity>

    @Query("UPDATE messages SET delivered = 1, ts = :newTs WHERE id = :id")
    suspend fun markMsgDeliveredAndResetTs(id: String, newTs: Long)

    @Query("UPDATE messages SET delivered = 1 WHERE ownerPhone = :ownerPhone AND chatPartnerPhone = :partnerPhone")
    suspend fun markAllAsDelivered(ownerPhone: String, partnerPhone: String)

    @Query("DELETE FROM messages WHERE ownerPhone = :ownerPhone AND chatPartnerPhone = :partnerPhone")
    suspend fun deleteMessagesForPartner(ownerPhone: String, partnerPhone: String)

    @Query("DELETE FROM messages WHERE ownerPhone = :ownerPhone")
    suspend fun deleteAllMessagesForOwner(ownerPhone: String)

    // Multi-select delete: only removes the messages locally for the current account (matches how
    // this app already treats delivery/history — each side keeps its own local copy).
    @Query("DELETE FROM messages WHERE id IN (:ids)")
    suspend fun deleteMessagesByIds(ids: List<String>)

    @Query("SELECT * FROM messages WHERE ownerPhone = :ownerPhone")
    suspend fun getAllMessagesForOwner(ownerPhone: String): List<MessageEntity>

    // Read receipts: mark every message I sent to this partner, up to (and including) the given
    // timestamp, as read — called when a /get_read_status poll reports the partner has caught up.
    @Query("""
        UPDATE messages SET isRead = 1
        WHERE ownerPhone = :ownerPhone AND chatPartnerPhone = :partnerPhone
          AND fromPhone = :ownerPhone AND ts <= :upToTs AND isRead = 0
    """)
    suspend fun markSentMessagesReadUpTo(ownerPhone: String, partnerPhone: String, upToTs: Long)

    // Edit: updates the text in place (on BOTH sides — this same query runs on the editor's own
    // device optimistically, and on the recipient's device when their app receives the edit event).
    @Query("UPDATE messages SET text = :newText, isEdited = 1 WHERE id = :messageId")
    suspend fun updateMessageText(messageId: String, newText: String)
}

@Dao
interface ChatPartnerDao {
    @Query("SELECT * FROM chat_partners WHERE ownerPhone = :ownerPhone ORDER BY lastMsgTimestamp DESC, name ASC")
    fun getAllPartners(ownerPhone: String): Flow<List<ChatPartnerEntity>>

    @Query("SELECT * FROM chat_partners WHERE ownerPhone = :ownerPhone ORDER BY lastMsgTimestamp DESC, name ASC")
    suspend fun getAllPartnersList(ownerPhone: String): List<ChatPartnerEntity>

    @Query("SELECT * FROM chat_partners WHERE ownerPhone = :ownerPhone")
    suspend fun getAllPartnersForOwner(ownerPhone: String): List<ChatPartnerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPartner(partner: ChatPartnerEntity)

    @Query("SELECT * FROM chat_partners WHERE ownerPhone = :ownerPhone AND phone = :phone")
    suspend fun getPartner(ownerPhone: String, phone: String): ChatPartnerEntity?

    @Query("UPDATE chat_partners SET unreadCount = :count WHERE ownerPhone = :ownerPhone AND phone = :phone")
    suspend fun updateUnreadCount(ownerPhone: String, phone: String, count: Int)

    @Query("UPDATE chat_partners SET lastMsg = :lastMsg WHERE ownerPhone = :ownerPhone AND phone = :phone")
    suspend fun updateLastMsg(ownerPhone: String, phone: String, lastMsg: String)

    @Query("UPDATE chat_partners SET online = :online WHERE ownerPhone = :ownerPhone AND phone = :phone")
    suspend fun updateOnlineStatus(ownerPhone: String, phone: String, online: Boolean)

    @Query("UPDATE chat_partners SET name = :name, username = :username, avatar = :avatar, online = :online WHERE ownerPhone = :ownerPhone AND phone = :phone")
    suspend fun updatePartnerProfile(ownerPhone: String, phone: String, name: String, username: String, avatar: String, online: Boolean)

    @Query("DELETE FROM chat_partners WHERE ownerPhone = :ownerPhone AND phone = :phone")
    suspend fun deletePartner(ownerPhone: String, phone: String)

    @Query("DELETE FROM chat_partners WHERE ownerPhone = :ownerPhone")
    suspend fun deleteAllPartnersForOwner(ownerPhone: String)
}

@Database(entities = [MessageEntity::class, ChatPartnerEntity::class], version = 8, exportSchema = false)
abstract class PixGramDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
    abstract fun chatPartnerDao(): ChatPartnerDao

    companion object {
        @Volatile
        private var INSTANCE: PixGramDatabase? = null

        fun getDatabase(context: Context): PixGramDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    PixGramDatabase::class.java,
                    "pixgram_database"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
