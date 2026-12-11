package com.mbush.notifymqtt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mbush.notifymqtt.data.InboxMessage
import com.mbush.notifymqtt.data.InboxStore
import com.mbush.notifymqtt.data.SentResponse
import com.mbush.notifymqtt.data.SettingsRepository
import com.mbush.notifymqtt.mqtt.ResponsePublisher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

class InboxActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initial = intent.data?.lastPathSegment
        val store = InboxStore.get(applicationContext)
        val settings = SettingsRepository(applicationContext)
        setContent {
            MaterialTheme {
                InboxScreen(initial, store) { id, response ->
                    withContext(Dispatchers.IO) {
                        ResponsePublisher.send(applicationContext, settings.settingsFlow.first(), id, response)
                    }
                }
            }
        }
    }
}

@Composable
private fun InboxScreen(
    initial: String?,
    store: InboxStore,
    send: suspend (String, SentResponse) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(initial) }
    var entries by remember { mutableStateOf<List<InboxMessage>>(emptyList()) }
    var detail by remember { mutableStateOf<InboxMessage?>(null) }
    var replies by remember { mutableStateOf<List<SentResponse>>(emptyList()) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var error by remember(selected) { mutableStateOf<String?>(null) }
    var draft by rememberSaveable(selected) { mutableStateOf("") }

    LaunchedEffect(selected) {
        loading = true
        detail = null
        replies = emptyList()
        while (true) {
            val id = selected
            if (id == null) {
                entries = withContext(Dispatchers.IO) { store.recent() }
            } else {
                val data = withContext(Dispatchers.IO) { store.find(id) to store.responses(id) }
                detail = data.first
                replies = data.second
            }
            now = System.currentTimeMillis()
            loading = false
            delay(1000)
        }
    }

    fun submit(entry: InboxMessage, existing: SentResponse? = null) {
        sending = true
        error = null
        val text = draft.trim()
        scope.launch {
            try {
                val response = existing ?: withContext(Dispatchers.IO) {
                    store.newResponse(entry.id, text)
                }
                if (existing == null) draft = ""
                send(entry.id, response)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "Unable to publish response. Retry from history."
            } finally {
                sending = false
            }
        }
    }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Notify inbox", style = MaterialTheme.typography.headlineSmall)
            if (selected == null) {
                if (entries.isEmpty()) Text(if (loading) "Loading..." else "No notifications yet.")
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(entries, key = { it.id }) { entry ->
                        Card(Modifier.fillMaxWidth().clickable { selected = entry.id }) {
                            Column(Modifier.padding(12.dp)) {
                                Text(if (entry.replyTopic != null) "Question" else entry.topic,
                                    style = MaterialTheme.typography.titleMedium)
                                Text(entry.payload, maxLines = 3)
                                Text(DateFormat.getDateTimeInstance().format(Date(entry.receivedAt)),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            } else {
                TextButton(onClick = { selected = null }, enabled = !sending) { Text("Back to inbox") }
                val entry = detail?.takeIf { it.id == selected }
                if (entry == null) {
                    Text(if (loading) "Loading..." else "Message not found.")
                } else {
                    Column(
                        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(if (entry.replyTopic != null) "Question" else "Notification",
                            style = MaterialTheme.typography.titleLarge)
                        Text(entry.topic, style = MaterialTheme.typography.labelMedium)
                        Text(DateFormat.getDateTimeInstance().format(Date(entry.receivedAt)))
                        Text(entry.payload, style = MaterialTheme.typography.bodyLarge)
                        if (entry.replyTopic != null) {
                            val open = entry.canReply(now)
                            Text(if (open) "May accept replies until closed or expired"
                                else "Question closed or expired")
                            replies.forEach { response ->
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(response.message)
                                        Text(if (response.sent) "Published to broker" else "Not confirmed")
                                        if (!response.sent && open) {
                                            TextButton(onClick = { submit(entry, response) },
                                                enabled = !sending) { Text("Retry") }
                                        }
                                    }
                                }
                            }
                            if (open) {
                                OutlinedTextField(value = draft, onValueChange = { draft = it },
                                    label = { Text("Your response") }, minLines = 3,
                                    modifier = Modifier.fillMaxWidth(), enabled = !sending)
                                Button(onClick = { submit(entry) },
                                    enabled = draft.isNotBlank() && !sending) {
                                    Text(if (sending) "Sending..." else "Send response")
                                }
                            }
                            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
}
