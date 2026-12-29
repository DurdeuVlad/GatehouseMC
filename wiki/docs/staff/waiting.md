---
title: Who is waiting
description: The list of all requests, and how to look at one of them.
keywords: [requests, list, pending, queue, show, history, page, offline]
---

```text
/gatehouse requests
```

{{ chat("/gatehouse requests", "Requests page 1", "Griefer_99 PENDING x1 [Approve] [Deny] [Block]", "Newbie_1 PENDING x3 [Approve] [Deny] [Block]") }}

`x3` means that this player has tried three times. The buttons work here too.

{{ shot("12-queue", "The same list in the server console and in older versions: number, state, name and tries.") }}

## More than the waiting ones

```text
/gatehouse requests approved
/gatehouse requests denied
/gatehouse requests blocked
/gatehouse requests all
/gatehouse requests all 2
```

The last line opens page 2. A page has 10 requests, and [you can change that](../servers/settings.md#minecraft-requestsperpage).

## One player

```text
/gatehouse show Alex_Builds
```

This gives the full number of the request, the state, the UUID and how often the player tried.

## You were not online

When you join, the chat tells you how many players are waiting:

{{ chat("2 whitelist requests are waiting. [View]") }}

Requests stay through a restart. If you want them on your phone, connect [Discord](../chat/discord.md) or [Telegram](../chat/telegram.md).

To switch the messages in the game off, for example because everything runs through Discord:

```text
/gatehouse config set minecraft.notifyStaff false
/gatehouse config set minecraft.remindStaffOnJoin false
```
