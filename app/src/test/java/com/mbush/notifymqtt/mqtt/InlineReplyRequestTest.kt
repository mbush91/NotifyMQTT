package com.mbush.notifymqtt.mqtt

import com.mbush.notifymqtt.data.InboxMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineReplyRequestTest {
    private val id = "994e86c3-918c-4c1b-b98e-bb218fc22e24"

    @Test fun preservesQuestionIdentityAndMultilineReply() {
        val request = InlineReplyRequest.parse(id, "  Yes\nBack up first.  ")
        assertEquals(InlineReplyRequest(id, "Yes\nBack up first."), request)
    }

    @Test fun rejectsMissingInvalidAndBlankInputs() {
        assertNull(InlineReplyRequest.parse(null, "Yes"))
        assertNull(InlineReplyRequest.parse("notify/test/responses/+", "Yes"))
        assertNull(InlineReplyRequest.parse("1-1-1-1-1", "Yes"))
        assertNull(InlineReplyRequest.parse(id, null))
        assertNull(InlineReplyRequest.parse(id, " \n "))
    }

    @Test fun onlyOpenQuestionsCanBeRepliedTo() {
        val question = InboxMessage(id, "notify/questions/$id", "Ready?", 0,
            "tcp://localhost:1883", "notify/responses/$id", 1000, false)
        assertTrue(question.canReply(999))
        assertFalse(question.canReply(1000))
        assertFalse(question.copy(closed = true).canReply(999))
        assertFalse(question.copy(replyTopic = null).canReply(999))
    }
}
