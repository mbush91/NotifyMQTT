package com.mbush.notifymqtt.mqtt

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.mbush.notifymqtt.data.InboxStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class InlineReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REPLY || intent.data?.scheme != "notify-inbox" ||
            intent.data?.host != "reply"
        ) return
        val request = InlineReplyRequest.parse(
            intent.data?.lastPathSegment,
            RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_TEXT),
        ) ?: return
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = InboxStore.get(app)
                val entry = store.find(request.questionId) ?: return@launch
                if (entry.replyTopic == null) return@launch
                val response = store.newResponse(entry.id, request.text)
                val publisher = MessagePublisher(app)
                if (!entry.canReply()) {
                    publisher.refreshQuestion(entry.id)
                    return@launch
                }

                // Persist the response first. WorkManager survives process death,
                // and the same response UUID is used if it is retried in the inbox.
                val work = OneTimeWorkRequestBuilder<InlineReplyWorker>()
                    .setInputData(workDataOf(
                        InlineReplyWorker.KEY_QUESTION to entry.id,
                        InlineReplyWorker.KEY_RESPONSE to response.id,
                    ))
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
                publisher.refreshQuestion(entry.id, "Sending response…")
                WorkManager.getInstance(app).enqueueUniqueWork(
                    "inline-reply-${response.id}", ExistingWorkPolicy.KEEP, work,
                ).result.get(5, TimeUnit.SECONDS)
            } catch (failure: Exception) {
                Log.w("NotifyMQTT", "Could not enqueue inline reply", failure)
                MessagePublisher(app).refreshQuestion(request.questionId, "Send not confirmed — open inbox")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "com.mbush.notifymqtt.action.INLINE_REPLY"
        const val KEY_TEXT = "inline_reply_text"
    }
}
