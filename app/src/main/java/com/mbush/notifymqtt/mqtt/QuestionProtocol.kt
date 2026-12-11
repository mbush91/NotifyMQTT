package com.mbush.notifymqtt.mqtt

import org.json.JSONObject
import java.util.UUID

data class QuestionEvent(
    val responseTopic: String,
    val message: String?,
    val expiresAt: Long,
    val closed: Boolean,
)

object QuestionProtocol {
    fun responseTopic(topic: String): String? {
        val levels = topic.split('/')
        if (levels.size < 3 || levels[levels.lastIndex - 1] != "questions") return null
        val id = levels.last()
        val uuid = runCatching { UUID.fromString(id) }.getOrNull() ?: return null
        if (uuid.toString() != id) return null
        return levels.dropLast(2).joinToString("/") + "/responses/" + id
    }

    fun parse(topic: String, payload: String): QuestionEvent? = runCatching {
        val replyTopic = responseTopic(topic) ?: return null
        val json = JSONObject(payload)
        if (json.optInt("version") != 1) return null
        when (json.optString("type")) {
            "closed" -> QuestionEvent(replyTopic, null, 0, true)
            "question" -> {
                val text = json.get("message") as? String ?: return null
                val expiry = json.getDouble("expires_at")
                if (text.isBlank() || !expiry.isFinite() || expiry <= 0 ||
                    expiry > Long.MAX_VALUE / 1000.0
                ) return null
                QuestionEvent(replyTopic, text, (expiry * 1000).toLong(), false)
            }
            else -> null
        }
    }.getOrNull()

    fun response(id: String, message: String, deviceId: String): String =
        JSONObject().put("version", 1).put("response_id", id)
            .put("message", message).put("device_id", deviceId).toString()
}
