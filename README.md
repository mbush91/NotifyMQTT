# NotifyMQTT

NotifyMQTT keeps MQTT subscriptions alive and routes messages to configurable behaviors.

## Subscription rules

```text
home/garage/door | ding
home/hot-tub/alerts | silent
zigbee2mqtt/+/availability | log
sensors/heartbeat | missing:15
```

`missing:X` sends one audible alert if no matching message arrives for X minutes. A new matching message resets the timer and re-arms the alert. `stale:X` and `watch:X` are accepted aliases.

`log` messages can be viewed in the app's log viewer. MQTT `+` and `#` wildcards are supported.

## Interactive questions and inbox

With NotifyMCP configured for MQTT_TOPIC=notify/test, add rules:

```text
notify/test/questions/+ | question
notify/test | ding
```

Put the question rule before overlapping generic filters. Questions use
version-1 JSON on notify/test/questions/{uuid}; replies use
notify/test/responses/{uuid} with version, response_id (UUID), message and
device_id. The question includes expires_at (Unix seconds); a closed event
on the question topic disables replies sooner. Both messages use QoS 1 and
are non-retained. Duplicate question IDs are suppressed, including after restart.

Tap a notification to view its full content, or open the persistent inbox
from the main screen. Questions have a response field and response history.
Question notifications also provide an Android inline **Reply** action (unlock
if required), so the app does not need to be opened. Type a reply and tap Send.
The reply is saved to the inbox, then published by an expedited background job.
The notification shows send status and retains the Reply action until closure.
Tap the notification to read the full question or retry unconfirmed replies.
Multiple replies are supported while the question remains open. Failed sends
are stored and can be retried using the same response ID. "Published to broker"
means MQTT acknowledgement, not confirmation that the requester received it.
Replies use the original broker with the current credentials; changing brokers
prevents sending old replies. If a closure is missed, the absolute expiration
is the fallback. Regular notification and log behaviors remain unchanged.

Grant the phone permission to subscribe to questions and publish responses;
use authenticated TLS and broker ACLs. The full protocol is documented in
[NotifyMCP](https://github.com/mbush91/NotifyMCP).

## Build

```bash
gradle --no-daemon testDebugUnitTest lintDebug assembleDebug
```

## License

MIT
