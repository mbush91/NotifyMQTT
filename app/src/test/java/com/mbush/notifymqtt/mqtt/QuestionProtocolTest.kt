package com.mbush.notifymqtt.mqtt

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QuestionProtocolTest {
    private val id = "994e86c3-918c-4c1b-b98e-bb218fc22e24"
    private val topic = "notify/test/questions/$id"

    @Test fun routesToExactResponseTopic() {
        assertEquals("notify/test/responses/$id", QuestionProtocol.responseTopic(topic))
        assertNull(QuestionProtocol.responseTopic("notify/test/questions/invalid"))
        assertNull(QuestionProtocol.responseTopic("notify/test/responses/$id"))
    }

    @Test fun parsesQuestionAndClosure() {
        val question = QuestionProtocol.parse(topic,
            """{"version":1,"type":"question","message":"Hello?","expires_at":1770000000.5}""")
        assertEquals("Hello?", question?.message)
        assertEquals(1770000000500L, question?.expiresAt)
        assertEquals(false, question?.closed)
        val closure = QuestionProtocol.parse(topic, """{"version":1,"type":"closed","status":"answered"}""")
        assertEquals(true, closure?.closed)
    }

    @Test fun rejectsMalformedQuestionsAndEncodesReplies() {
        assertNull(QuestionProtocol.parse(topic, "not json"))
        assertNull(QuestionProtocol.parse(topic, """{"version":2,"type":"closed"}"""))
        assertNull(QuestionProtocol.parse(topic, """{"version":1,"type":"question","message":" "}"""))
        val json = JSONObject(QuestionProtocol.response(id, "Yes", "phone"))
        assertEquals(1, json.getInt("version"))
        assertEquals(id, json.getString("response_id"))
        assertEquals("Yes", json.getString("message"))
        assertEquals("phone", json.getString("device_id"))
    }
}
