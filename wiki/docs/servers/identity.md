---
title: Offline mode, proxies, Bedrock
description: What an approval is worth, and how it works behind Velocity or Geyser.
keywords: [online-mode, cracked, uuid, velocity, bungeecord, geyser, floodgate, bedrock, impersonate, verified]
---

Gatehouse puts exactly that player on the whitelist that the server saw. That works in all these cases:

| Your server | What the request says | What an approval means |
|---|---|---|
| **`online-mode=true`** | Verified Minecraft account | This account, also after a new name |
| **Behind a proxy** that passes the accounts on, such as Velocity | Verified Minecraft account | The same |
| **Bedrock players** through Geyser with Floodgate | Bedrock account (Floodgate) | This Bedrock account |
| **`online-mode=false`** | Offline mode, not verified | **Everybody who uses this name** |

In the chat, point at the name of the player to read it.

!!! warning "With online-mode=false a name proves nothing"
    The game does not check who a name belongs to. If you approve `Alice`, anybody who joins as `Alice` gets in. Gatehouse cannot change that. Use a mod with a password for each player, or `online-mode=true`.

## Bedrock names

They often start with a dot, and then a command needs quotes:

```text
/gatehouse approve ".Steve"
```

## The proxy

Gatehouse belongs on the Minecraft server, not on the proxy. If the proxy passes on accounts and all requests still say "not verified", the server does not get them. Check the forwarding settings of the proxy and of the server.
