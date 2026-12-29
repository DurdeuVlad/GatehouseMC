---
title: What the player reads
description: Every message on the screen of a player who could not join, and what to do about it.
keywords: [not whitelisted, request submitted, pending, denied, blocked, cannot join, failed to connect, message]
---

Players install nothing. They see the normal screen of the game, with one of these texts. All of them [can be reworded](../own/texts.md).

## First try

{{ screen("reject.unknown") }}

The request is sent. **Wait until somebody says yes, then connect again.** Trying more often does not send more requests.

## Trying again too early

{{ screen("reject.pending") }}

The team has not decided yet.

## Denied

{{ screen("Your whitelist request was denied. You may request again in 23h 54m. Contact a server administrator if you need an earlier review.") }}

After that time, the next try sends a new request.

## Blocked

{{ screen("reject.blocked", "Griefer_99") }}

No more requests from this name.

## Less often

| Text | Why |
|---|---|
| This server is not taking whitelist requests right now. | The owner [switched new requests off](../servers/bots.md#take-no-new-requests) |
| You are not whitelisted on this server. | The name is on the [list of names to ignore](../servers/bots.md#ignore-names) |
| Gatehouse is receiving too many new whitelist requests. | Many new players in the same minute. Try again in a moment |
| Gatehouse already has the maximum number of pending whitelist requests. | The list is full. Somebody on the team has to work through it |
| The Gatehouse whitelist request service is temporarily unavailable. | Something is wrong on the server. The team sees more with `/gatehouse status` |

## Tell them where to find you

Add a last line for players who are turned away, such as your Discord:

```text
/gatehouse config set requests.supportMessage Ask us on discord.gg/example
```

It appears under "denied" and "blocked", not under the first two. For those, [change the text itself](../own/texts.md).
