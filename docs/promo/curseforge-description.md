![Gatehouse](https://media.forgecdn.net/attachments/2448/6/banner-png.png)

**Whitelist requests that run themselves.** On an offline-mode server, an unknown player who tries to join is turned away by the whitelist, and Gatehouse quietly files a request for them. Your staff approve it in game, from the console, or with one button on Discord or Telegram. The player reconnects and plays. Players install nothing.

## Why server owners use it

*   **No forms, no "DM an admin".** Trying to join *is* the request. The player sees a clear message telling them it was submitted and to try again after approval.
*   **Approve from your phone.** Optional Discord and Telegram bots post each request with **Approve**, **Deny**, **Block** and **Undo** buttons. Every click asks to confirm, and only the users and roles you allow can click.
*   **Minecraft's whitelist stays in charge.** Approving adds the name to the normal `whitelist.json`; undoing removes it. Gatehouse never replaces vanilla access control, so removing the mod breaks nothing.
*   **Built to be left alone.** Requests live in SQLite and survive restarts. If Discord or Telegram is down, notifications wait in an outbox and go out later. Retries never create duplicate requests.
*   **Spam-proof.** Rate limits for new requests, a cap on pending requests, a cooldown after a denial (24 hours by default) and permanent blocks for troublemakers.
*   **Private by design.** No IP addresses are stored. Bot tokens can come from environment variables such as `${DISCORD_TOKEN}` and are never written back to disk.

## What players see

| Situation | Message on the disconnect screen |
| --- | --- |
| First try | Whitelist request submitted for *name*. An administrator must approve it before you can join. |
| Trying again | Your whitelist request for *name* is still pending. You do not need to create another request. |
| Denied | Your whitelist request was denied. You may request again in 23h 54m. |
| Blocked | Whitelist requests for *name* are blocked. Contact a server administrator. |

All messages are translatable. English and Romanian ship in the jar (`"language": "ro_ro"` in the config).

## Commands

Everything lives under `/gatehouse`, with tab-complete:

| Command | What it does |
| --- | --- |
| <code>/gatehouse requests [pending / approved / denied / blocked / all]</code> | The request queue, 10 per page |
| <code>/gatehouse show &lt;name or id&gt;</code> | One request: status, offline UUID, attempts |
| <code>/gatehouse approve / deny / block &lt;name&gt; [reason]</code> | Decide a request |
| <code>/gatehouse undo &lt;name&gt;</code> / <code>unblock &lt;name&gt;</code> | Reverse a decision |
| <code>/gatehouse setup discord / telegram</code> | Link staff accounts with a one-time code |
| <code>/gatehouse status</code> / <code>reload</code> | Health check, reload the config |

Separate permission levels for viewing (2), deciding (3) and managing (4) are set in the config. The same commands work from the server console, and Discord gets a `/gatehouse` slash command.

## Quick start

1.  Set `online-mode=false` and `white-list=true` in `server.properties`.
2.  Drop the jar matching your loader and Minecraft version into `mods/` (Fabric also needs Fabric API).
3.  Start the server once. Gatehouse creates `config/gatehousemc/config.json` and its request database.
4.  Optional: enable Discord or Telegram in the config, then run `/gatehouse setup discord` to link your staff.

## Supported versions

| Minecraft | Fabric | NeoForge | Forge | Gatehouse |
| --- | --- | --- | --- | --- |
| 1.21.1 | Yes | Yes | | 1.2.2 |
| 1.20.1 | | | Yes | 1.2.2 |
| 1.14.4 to 1.21.4 | Yes | | | 1.0.2 (older feature set) |

Server-side only. License: MIT, free to include in any modpack or server pack.

## Offline-mode notice

Servers with `online-mode=false` do not check account ownership with Mojang or Microsoft. Approving a username gives access to the offline profile for that name; it does not authenticate the account. Gatehouse makes whitelisting easy, it does not make offline mode secure.

Source: [GitHub](https://github.com/DurdeuVlad/GatehouseMC) · Issues: [GitHub issues](https://github.com/DurdeuVlad/GatehouseMC/issues) · Setup guide: [README](https://github.com/DurdeuVlad/GatehouseMC/blob/main/README.md)

***

Found a bug, or have an idea for this mod? Tell us in the [Dwurdy Workshop Discord](https://discord.gg/JEEffxDDMW), where we maintain it. Developers, testers, 3D modellers and 2D artists are welcome, and any help is appreciated.

We also maintain: [Create: Contour](https://www.curseforge.com/minecraft/mc-mods/create-contour), [Dawnmine](https://www.curseforge.com/minecraft/mc-mods/dawnmine), [Dungeon World](https://www.curseforge.com/minecraft/mc-mods/dungeon-world), [Dwurdy Sharks](https://www.curseforge.com/minecraft/mc-mods/dwurdy-sharks), [HeapHammer](https://www.curseforge.com/minecraft/mc-mods/heaphammer), [ItemGraph](https://www.curseforge.com/minecraft/mc-mods/itemgraph), [Lifepath](https://www.curseforge.com/minecraft/mc-mods/lifepath), [Straja](https://www.curseforge.com/minecraft/mc-mods/straja), [StoryNPCs](https://www.curseforge.com/minecraft/mc-mods/storynpcs).
