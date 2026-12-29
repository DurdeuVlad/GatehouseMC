---
title: Bots and floods
description: Keep scanners and spam out of your list.
keywords: [spam, scanner, bot attack, flood, rate limit, ignore, close requests, maximum]
---

## Ignore names

{{ picture("bots", "They all want in, and nobody is behind them.", "A crowd of grey figures without faces stands in front of the closed gate") }}

Some bots try to join every open server, always with the same name. `*` stands for any characters:

```text
/gatehouse config add requests.ignoredNames Bot*
/gatehouse config remove requests.ignoredNames Bot*
```

These names read "You are not whitelisted on this server" and never make a request.

## Take no new requests

During an attack, before an event, or when the server is full:

```text
/gatehouse config set requests.acceptNew false
```

{{ screen("reject.closed") }}

Requests that already wait can still be answered. Set it to `true` to open again.

## The limits

| What | Default | Setting |
|---|---|---|
| New requests at the same moment | 10 | `requests.newRequestBurst` |
| New requests per minute after that | 30 | `requests.newRequestRatePerMinute` |
| Requests that can wait | 500 | `requests.maxPendingRequests` |
| Wait after a denial | 24 hours | `requests.denialCooldownMinutes` |

One player who tries a hundred times makes one request.

## What it cannot do

Minecraft itself can freeze when many refused players connect at the same instant, with or without Gatehouse. Limit new connections in your firewall or proxy.
