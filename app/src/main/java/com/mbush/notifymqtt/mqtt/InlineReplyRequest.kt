package com.mbush.notifymqtt.mqtt

import java.util.UUID

data class InlineReplyRequest(val questionId: String, val text: String) {
    companion object {
        fun parse(id: String?, text: CharSequence?): InlineReplyRequest? {
            if (id == null) return null
            val canonical = runCatching { UUID.fromString(id).toString() }.getOrNull()
            if (canonical != id) return null
            val message = text?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: return null
            return InlineReplyRequest(id, message)
        }
    }
}
