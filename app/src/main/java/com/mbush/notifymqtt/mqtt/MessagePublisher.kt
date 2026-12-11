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
        if (event.closed) refreshQuestion(store.questionId(broker, topic))
    }

    // Serialize updates from the MQTT callback and reply worker; always re-read
    // the database so a late worker result cannot reopen a closed question.
    fun refreshQuestion(id: String, status: String? = null) = synchronized(updateLock) {
        val entry = store.find(id) ?: return@synchronized
        if (entry.replyTopic == null || entry.payload.isEmpty()) return@synchronized
        if (manager.activeNotifications.none { it.tag == id && it.id == 0 }) return@synchronized
        try {
            manager.notify(id, 0, helper.messageNotification(entry, true, status))
        } catch (_: SecurityException) {
            // The inbox retains all replies even when notifications are disabled.
        }
    }

    private fun notify(entry: InboxMessage, sound: Boolean) = synchronized(updateLock) {
        try {
            manager.notify(entry.id, 0, helper.messageNotification(entry, sound))
        } catch (_: SecurityException) {
            // Still available in the inbox when notification permission is denied.
        }
    }

    companion object {
        private val updateLock = Any()
    }
}
