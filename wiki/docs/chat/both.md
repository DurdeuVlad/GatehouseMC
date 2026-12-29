---
title: Use both
description: Discord first and Telegram as a spare, or every request in both.
keywords: [fallback, fanout, routing, primary, two chats, discord and telegram]
---

Connect [Discord](discord.md) and [Telegram](telegram.md) one after the other. Then choose:

## One as a spare

This is the default. A request goes to the first chat that works. If Discord is down, it goes to Telegram.

```text
/gatehouse config set routing.mode PRIMARY_FALLBACK
/gatehouse config set routing.providers discord telegram
```

The second line gives the order. Turn it around to make Telegram the first one.

## Every request in both

{{ picture("two-ways", "One request, two messengers.", "Two messengers with letters run out of the open gate in different directions") }}

```text
/gatehouse config set routing.mode FANOUT
```

Whoever answers first decides. The message in the other chat then shows the decision too.

## Only one

```text
/gatehouse config set routing.providers telegram
```

Messages in the game are separate from all this. They always come, unless you [switch them off](../staff/waiting.md#you-were-not-online).
