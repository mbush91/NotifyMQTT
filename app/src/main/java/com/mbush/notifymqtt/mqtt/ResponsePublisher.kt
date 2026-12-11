package com.mbush.notifymqtt.mqtt

import android.content.Context
import com.mbush.notifymqtt.data.AppSettings
import com.mbush.notifymqtt.data.InboxStore
import com.mbush.notifymqtt.data.SentResponse
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.util.UUID
import javax.net.ssl.SSLSocketFactory

object ResponsePublisher {
    @Synchronized
    private fun deviceId(context: Context): String {
        val prefs = context.getSharedPreferences("notify_device", Context.MODE_PRIVATE)
        return prefs.getString("id", null) ?: UUID.randomUUID().toString().also {
            check(prefs.edit().putString("id", it).commit())
        }
    }

    fun send(context: Context, settings: AppSettings, messageId: String, response: SentResponse) {
        val store = InboxStore.get(context)
        val entry = requireNotNull(store.find(messageId)) { "Question not found" }
        require(entry.canReply()) { "Question is closed or expired" }
        require(entry.broker == settings.brokerUri) { "Reconnect to the original MQTT broker" }
        require(QuestionProtocol.responseTopic(entry.topic) == entry.replyTopic) { "Invalid reply topic" }
        val client = MqttAsyncClient(settings.brokerUri, "notify-reply-" + UUID.randomUUID(),
            MemoryPersistence())
        val options = MqttConnectOptions().apply {
            isCleanSession = true
            connectionTimeout = 10
            if (settings.username.isNotBlank()) setUserName(settings.username)
            if (settings.password.isNotBlank()) setPassword(settings.password.toCharArray())
            if (settings.useTls) setSocketFactory(SSLSocketFactory.getDefault())
        }
        try {
            client.connect(options).waitForCompletion(15_000)
            require(store.find(messageId)?.canReply() == true) { "Question is closed or expired" }
            val payload = QuestionProtocol.response(response.id, response.message, deviceId(context))
            client.publish(requireNotNull(entry.replyTopic), payload.toByteArray(Charsets.UTF_8),
                1, false).waitForCompletion(10_000)
            store.markSent(response.id)
        } finally {
            runCatching { if (client.isConnected) client.disconnect().waitForCompletion(5_000) }
            runCatching { client.close() }
        }
    }
}
