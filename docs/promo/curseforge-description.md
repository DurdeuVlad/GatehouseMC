![Gatehouse](https://media.forgecdn.net/attachments/2448/6/banner-png.png)

**Whitelist requests that run themselves.** An unknown player tries to join, the whitelist turns them away, and Gatehouse quietly files a request. Your staff approve it in game, from the console, or with one button in Discord or Telegram. The player reconnects and plays. Players install nothing.

## Why server owners use it

*   **No forms, no "DM an admin".** Trying to join *is* the request. The player sees a clear message that it was submitted.
*   **Works the moment you install it.** Staff who are online get a chat message with **Approve** and **Deny** buttons. No config needed.
*   **Approve from your phone.** Run `/gatehouse setup discord` or `telegram`, enter a code in the chat you want, done. No channel or user IDs to look up.
*   **Minecraft's whitelist stays in charge.** Approving adds the player to the normal `whitelist.json`; undoing removes them. Removing the mod breaks nothing.
*   **Made for modpacks.** Tested on a dedicated server beside 192 other mods. Its libraries are private, so they do not clash with other mods.
*   **Make it your own.** Every setting and every text can be changed in the game with `/gatehouse config`, no files needed. Your words, your colors, your language.
*   **Built to be left alone.** Requests survive restarts. If Discord or Telegram is down, messages go out later.
*   **Spam-proof.** Rate limits, a cap on open requests, a cooldown after a denial and permanent blocks.
*   **Private by design.** No IP addresses are stored.

## What players see

| Situation | Message on the disconnect screen |
| --- | --- |
| First try | Whitelist request submitted for *name*. An administrator must approve it before you can join. |
| Trying again | Your whitelist request for *name* is still pending. You do not need to create another request. |
| Denied | Your whitelist request was denied. You may request again in 23h 54m. |
| Blocked | Whitelist requests for *name* are blocked. Contact a server administrator. |

Reword any of these, with colors: <code>/gatehouse config set text.reject.unknown &6Hello {0}!</code>

Player messages come in English, German, Spanish, French, Brazilian Portuguese, Russian, Simplified Chinese and Romanian.

## Commands

| Command | What it does |
| --- | --- |
| <code>/gatehouse requests</code> | Who is waiting |
| <code>/gatehouse approve / deny / block NAME [reason]</code> | Decide a request |
| <code>/gatehouse undo / reopen / unblock NAME</code> | Change your mind |
| <code>/gatehouse setup discord / telegram</code> | Connect a chat |
| <code>/gatehouse config</code> | See and change every setting and text |
| <code>/gatehouse status</code> / <code>reload</code> | Check that everything works, reload the config |

LuckPerms and other permission mods can grant `gatehousemc.view`, `gatehousemc.decide` and `gatehousemc.manage`. Without one, operator levels 2, 3 and 4 apply.

## Quick start

1.  Set `white-list=true` in `server.properties`.
2.  Put the jar for your loader and Minecraft version into `mods/` (Fabric also needs Fabric API).
3.  Start the server.

Works with online mode, offline mode, and behind Velocity or Geyser with Floodgate.

## Make it your own

*   Stop taking new requests, or ignore server scanners by name.
*   Choose the buttons staff see, and whether they press once or twice.
*   Discord: mention a role, show colored cards, lay out the message yourself. Telegram: post into one topic, send silently.
*   Change operator levels, cooldowns, limits and how long records are kept.
*   Modpacks can ship `config/gatehousemc/config.json` and the `lang` folder. `SETTINGS.txt` beside them explains every setting.

A fresh install needs none of this. Every setting starts with a sensible default.

## Supported versions

| Minecraft | Fabric | NeoForge | Forge | Gatehouse |
| --- | --- | --- | --- | --- |
| 26.3 | Yes | Yes | | 1.6.1 |
| 26.1.2 | Yes | Yes | | 1.6.1 |
| 1.21.1 | Yes | Yes | | 1.6.1 |
| 1.20.1 | Yes | | Yes | 1.6.1 |
| 1.14.4 to 1.21.4 | Yes | | | 1.0.3 (older feature set) |

Minecraft 26.1.2 and 26.3 need Java 25. On Fabric, those two versions show Minecraft's own "Run Command" screen after staff click a button in chat.

Server-side only. License: MIT, free to include in any modpack or server pack.

## Offline-mode notice

Servers with `online-mode=false` do not check who owns a name. Approving a name lets in anyone who joins with it.

Source: [GitHub](https://github.com/DurdeuVlad/GatehouseMC) · Issues: [GitHub issues](https://github.com/DurdeuVlad/GatehouseMC/issues) · Setup guide: [README](https://github.com/DurdeuVlad/GatehouseMC/blob/main/README.md)

***

Found a bug, or have an idea for this mod? Tell us in the [Dwurdy Workshop Discord](https://discord.gg/JEEffxDDMW), where we maintain it. Developers, testers, 3D modellers and 2D artists are welcome, and any help is appreciated.

We also maintain: [Create: Contour](https://www.curseforge.com/minecraft/mc-mods/create-contour), [Dawnmine](https://www.curseforge.com/minecraft/mc-mods/dawnmine), [Dungeon World](https://www.curseforge.com/minecraft/mc-mods/dungeon-world), [Dwurdy Sharks](https://www.curseforge.com/minecraft/mc-mods/dwurdy-sharks), [HeapHammer](https://www.curseforge.com/minecraft/mc-mods/heaphammer), [ItemGraph](https://www.curseforge.com/minecraft/mc-mods/itemgraph), [Lifepath](https://www.curseforge.com/minecraft/mc-mods/lifepath), [Straja](https://www.curseforge.com/minecraft/mc-mods/straja), [StoryNPCs](https://www.curseforge.com/minecraft/mc-mods/storynpcs).
