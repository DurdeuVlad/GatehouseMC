---
title: Questions and problems
description: When no request arrives, a bot is silent, or a player still cannot join.
keywords: [not working, problem, error, no request, help, status, troubleshooting, luckperms, removed]
---

Start with this. It says in plain words what works and what does not:

```text
/gatehouse status
```

{{ chat("/gatehouse status", "Gatehouse 1.6.1 is working.", "Players waiting: 0", "Discord: off. To use it: /gatehouse setup discord", "Telegram: off. To use it: /gatehouse setup telegram") }}

## Everybody can join, and no request arrives

The whitelist of the game is off. Set `white-list=true` in `server.properties` and restart, or type `/whitelist on`.

## Operators do not make a request

That is how the game works: operators may join without being on the whitelist.

## I approved a player and they still cannot join

1. Did they connect again? The approval does not open their game.
2. Is it the same name? `/gatehouse show <player>` shows the name that asked.
3. Does another mod or proxy turn them away? Then their screen shows a text that is not on [this list](staff/player.md).

## LuckPerms turns everybody away

On NeoForge 1.21.1 use LuckPerms 5.4.150. The older 5.4.140 refuses every player with "Invalid player data", with or without Gatehouse.

## The buttons do nothing

- You need the permission to decide. See [Permissions](servers/permissions.md).
- On Fabric for 26.1.2 and 26.3, press "Run Command" in the window that the game opens.
- In Discord and Telegram, press **Confirm** within a minute. After that, start again.

## Nothing arrives in Discord or Telegram

`/gatehouse status` names the reason. The usual ones are on [Connect Discord](chat/discord.md#it-does-not-work) and [Connect Telegram](chat/telegram.md#it-does-not-work). Requests that came in meanwhile are not lost. They are sent as soon as the chat works.

## I made a mistake in the config file

The server still starts, and the normal whitelist still works. `/gatehouse status` or the server log says what to fix. Correct the file, then run `/gatehouse reload`.

## What happens when I remove Gatehouse?

Everybody you approved stays on the whitelist. New players see the normal "You are not whitelisted on this server!" again. Blocks stop counting, but whoever is not on the whitelist cannot join anyway.

## The server freezes when many bots connect

Minecraft itself can freeze when many refused players connect at the same instant, with or without Gatehouse. Limit new connections in your firewall or proxy. [Bots and floods](servers/bots.md) has the rest.

## Still stuck?

[Open an issue on GitHub](https://github.com/DurdeuVlad/GatehouseMC/issues) with the answer of `/gatehouse status` and the server log. Take the bot token out first.
