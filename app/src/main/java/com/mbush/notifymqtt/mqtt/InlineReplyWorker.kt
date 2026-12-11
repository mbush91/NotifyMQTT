package com.mbush.notifymqtt.mqtt

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mbush.notifymqtt.data.InboxStore
import com.mbush.notifymqtt.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class InlineReplyWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val questionId = inputData.getString(KEY_QUESTION) ?: return@withContext Result.failure()
        val responseId = inputData.getString(KEY_RESPONSE) ?: return@withContext Result.failure()
        val store = InboxStore.get(applicationContext)
        val publisher = MessagePublisher(applicationContext)
        val response = store.responses(questionId).firstOrNull { it.id == responseId }
            ?: return@withContext Result.failure()

        // WorkManager can restart a worker after process death. Do not send an
        // already acknowledged response; otherwise use the original response ID.
        try {
            if (!response.sent) {
                val settings = SettingsRepository(applicationContext).settingsFlow.first()
                ResponsePublisher.send(applicationContext, settings, questionId, response)
            }
            publisher.refreshQuestion(questionId, "Response published — reply again if needed")
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            publisher.refreshQuestion(questionId, "Send not confirmed — open inbox to retry")
            // The original response remains in history for explicit retry. Avoid
            // delayed automatic retries outside the requester's response window.
            Result.failure()
        }
    }

    companion object {
        const val KEY_QUESTION = "question_id"
        const val KEY_RESPONSE = "response_id"
    }
}
