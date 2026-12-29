---
title: Install it
description: One file on the server, nothing for the players.
keywords: [install, setup, download, requirements, fabric api, update, remove, white-list]
---

1. Download the file for your Minecraft version and loader from [CurseForge](https://www.curseforge.com/minecraft/mc-mods/gatehousemc). Not sure? [Which file do I need?](versions.md)
2. Put it into the `mods` folder of the server. On Fabric you also need [Fabric API](https://www.curseforge.com/minecraft/mc-mods/fabric-api).
3. Set `white-list=true` in `server.properties`.
4. Start the server.

That is all. Players install nothing.

## Try it

Ask a friend who is not on the whitelist to connect. You need to be online as an operator of level 3 or higher.

{{ chat("Alex_Builds wants to join the server. [Approve] [Deny] [Block]") }}

Click **[Approve]**, and let them connect again. Nobody around? `/gatehouse status` should answer "Gatehouse 1.6.1 is working."

Operators are never asked. The game lets them in without the whitelist.

## Then, if you like

- [Connect Discord](../chat/discord.md) or [Telegram](../chat/telegram.md), so requests reach you when nobody is online.
- [Tell players where to find you](../staff/player.md#tell-them-where-to-find-you).
- [Give your moderators access](permissions.md) without making them operators.

## Update

Stop the server, replace the file, start it. Requests, decisions, settings and your own texts stay. The same is true when you move to a newer Minecraft version: keep the folder `config/gatehousemc`.

## Remove

Stop the server and delete the file. Everybody you approved stays on the whitelist of the game. Delete `config/gatehousemc` too if you do not need the history.
