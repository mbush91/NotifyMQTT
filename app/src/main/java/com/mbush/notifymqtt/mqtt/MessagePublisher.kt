package com.mbush.notifymqtt.mqtt

import android.app.NotificationManager
import android.content.Context
import com.mbush.notifymqtt.data.InboxMessage
import com.mbush.notifymqtt.data.InboxStore

class MessagePublisher(context: Context) {
    private val appContext = context.applicationContext
    private val helper = NotificationHelper(appContext)
    private val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val store = InboxStore.get(appContext)

    fun show(topic: String, payload: String, sound: Boolean) {
        notify(store.saveNotification(topic, payload), sound)
    }

    fun question(broker: String, topic: String, payload: String) {
        val event = QuestionProtocol.parse(topic, payload) ?: return
        store.recordQuestion(broker, topic, event)?.let { notify(it, true) }
    }

    private fun notify(entry: InboxMessage, sound: Boolean) {
        try {
            val title = if (entry.replyTopic == null) entry.topic else "Question: ${entry.topic}"
            manager.notify(entry.id, 0, helper.messageNotification(entry.id, title, entry.payload, sound))
        } catch (_: SecurityException) {
            // Still available in the inbox when notification permission is denied.
        }
    }
}
