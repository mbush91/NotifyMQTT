package com.mbush.notifymqtt.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.mbush.notifymqtt.mqtt.QuestionEvent
import java.util.UUID

data class InboxMessage(
    val id: String,
    val topic: String,
    val payload: String,
    val receivedAt: Long,
    val broker: String?,
    val replyTopic: String?,
    val expiresAt: Long,
    val closed: Boolean,
) {
    fun canReply(now: Long = System.currentTimeMillis()): Boolean =
        replyTopic != null && !closed && now < expiresAt
}

data class SentResponse(val id: String, val message: String, val sent: Boolean)

class InboxStore private constructor(context: Context) :
    SQLiteOpenHelper(context, "notify_inbox.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE messages (
            id TEXT PRIMARY KEY, topic TEXT NOT NULL, payload TEXT NOT NULL,
            received INTEGER NOT NULL, broker TEXT, reply_topic TEXT,
            expires INTEGER NOT NULL, closed INTEGER NOT NULL
        )""")
        db.execSQL("""CREATE TABLE responses (
            id TEXT PRIMARY KEY, message_id TEXT NOT NULL, message TEXT NOT NULL,
            created INTEGER NOT NULL, sent INTEGER NOT NULL
        )""")
        db.execSQL("CREATE INDEX response_message ON responses(message_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun saveNotification(topic: String, payload: String): InboxMessage {
        val entry = InboxMessage(UUID.randomUUID().toString(), topic, payload,
            System.currentTimeMillis(), null, null, 0, false)
        writableDatabase.insertOrThrow("messages", null, values(entry))
        return entry
    }

    // A closure received before the question creates a tombstone, preventing late
    // QoS redelivery from reopening it. The broker is part of the local identity.
    fun questionId(broker: String, topic: String): String =
        UUID.nameUUIDFromBytes("$broker\u0000$topic".toByteArray(Charsets.UTF_8)).toString()

    fun recordQuestion(broker: String, topic: String, event: QuestionEvent): InboxMessage? {
        val id = questionId(broker, topic)
        val now = System.currentTimeMillis()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val old = find(id)
            if (event.closed) {
                if (old == null) {
                    val entry = InboxMessage(id, topic, "", now, broker, event.responseTopic, 0, true)
                    db.insertOrThrow("messages", null, values(entry))
                } else {
                    db.update("messages", ContentValues().apply { put("closed", 1) },
                        "id = ?", arrayOf(id))
                }
                db.setTransactionSuccessful()
                return null
            }
            if (old != null) {
                if (old.closed && old.payload.isEmpty()) {
                    db.update("messages", ContentValues().apply {
                        put("payload", requireNotNull(event.message))
                        put("expires", event.expiresAt)
                    }, "id = ?", arrayOf(id))
                }
                db.setTransactionSuccessful()
                return null
            }
            val entry = InboxMessage(id, topic, requireNotNull(event.message), now, broker,
                event.responseTopic, event.expiresAt, event.expiresAt <= now)
            db.insertOrThrow("messages", null, values(entry))
            db.setTransactionSuccessful()
            return entry.takeUnless { it.closed }
        } finally {
            db.endTransaction()
        }
    }

    fun find(id: String): InboxMessage? = query("id = ?", arrayOf(id), "1").firstOrNull()

    fun recent(): List<InboxMessage> = query("reply_topic IS NULL OR payload != ''", null, null)

    private fun query(where: String, args: Array<String>?, limit: String?): List<InboxMessage> =
        readableDatabase.query("messages",
            arrayOf("id", "topic", "payload", "received", "broker", "reply_topic", "expires", "closed"),
            where, args, null, null, "received DESC", limit).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(InboxMessage(
                    cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getLong(3),
                    cursor.getString(4), cursor.getString(5), cursor.getLong(6), cursor.getInt(7) == 1,
                ))
            }
        }

    fun responses(id: String): List<SentResponse> = readableDatabase.query(
        "responses", arrayOf("id", "message", "sent"), "message_id = ?", arrayOf(id),
        null, null, "created ASC",
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(SentResponse(
                cursor.getString(0), cursor.getString(1), cursor.getInt(2) == 1,
            ))
        }
    }

    fun newResponse(messageId: String, text: String): SentResponse {
        require(text.isNotBlank())
        val response = SentResponse(UUID.randomUUID().toString(), text, false)
        writableDatabase.insertOrThrow("responses", null, ContentValues().apply {
            put("id", response.id)
            put("message_id", messageId)
            put("message", text)
            put("created", System.currentTimeMillis())
            put("sent", 0)
        })
        return response
    }

    fun markSent(id: String) {
        writableDatabase.update("responses", ContentValues().apply { put("sent", 1) },
            "id = ?", arrayOf(id))
    }

    private fun values(entry: InboxMessage) = ContentValues().apply {
        put("id", entry.id)
        put("topic", entry.topic)
        put("payload", entry.payload)
        put("received", entry.receivedAt)
        put("broker", entry.broker)
        put("reply_topic", entry.replyTopic)
        put("expires", entry.expiresAt)
        put("closed", if (entry.closed) 1 else 0)
    }

    companion object {
        @Volatile private var instance: InboxStore? = null
        fun get(context: Context): InboxStore = instance ?: synchronized(this) {
            instance ?: InboxStore(context.applicationContext).also { instance = it }
        }
    }
}
