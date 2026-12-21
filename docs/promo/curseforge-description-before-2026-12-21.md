# Gatehouse

A server-side Fabric mod for private servers running in offline mode. It turns whitelist requests into an approval queue for your staff.

## How it works

When an unknown player tries to join:

1.  Gatehouse detects the vanilla whitelist rejection.

2.  It saves a request automatically.

3.  Staff review it in game, or get optional Discord and Telegram notifications.

4.  Approving adds the player to Minecraft's native whitelist.

5.  The player reconnects and gets in.

Players do not need a client mod, a Discord account or any outside registration.

## Features

*   Automatic whitelist request creation.

*   Optional Discord and Telegram approval workflows.

*   In-game commands: `/gatehouse`, `/gh` and `/wlreq`.

*   Actions: approve, deny, block, unblock, undo, status and reload.

*   SQLite storage, so requests survive restarts and outages.

*   Minecraft's native whitelist stays the source of truth.

*   Server-side only. Client IP addresses are not stored by default.

## Installation

1.  Put the file matching your Minecraft version in the server's `mods/` folder.

2.  Install Fabric Loader and Fabric API for the same Minecraft version.

3.  Start the server once. This creates `config/gatehousemc/config.json` and the request database.

4.  Optionally set up the Discord or Telegram integration. Secrets can come from environment variables such as `${DISCORD_TOKEN}` and `${TELEGRAM_BOT_TOKEN}`.

Builds are published for Minecraft 1.14.4 through 1.21.4. Pick the exact file for your version, since Java and loader requirements differ between versions.

## Offline-mode notice

Servers with `online-mode=false` do not check Minecraft account ownership with Mojang or Microsoft. Approving a username gives access to the offline profile for that name. It does not authenticate the account.

## Links

*   Source: [https://github.com/DurdeuVlad/GatehouseMC](https://github.com/DurdeuVlad/GatehouseMC)

*   Issue tracker: [https://github.com/DurdeuVlad/GatehouseMC/issues](https://github.com/DurdeuVlad/GatehouseMC/issues)

*   Setup guide: [https://github.com/DurdeuVlad/GatehouseMC/blob/main/README.md](https://github.com/DurdeuVlad/GatehouseMC/blob/main/README.md)

***

Found a bug, or have an idea for this mod? Tell us in the [Dwurdy Workshop Discord](https://discord.gg/JEEffxDDMW), where we maintain it. Developers, testers, 3D modellers and 2D artists are welcome, and any help is appreciated.

We also maintain: [Create: Contour](https://www.curseforge.com/minecraft/mc-mods/create-contour), [Dawnmine](https://www.curseforge.com/minecraft/mc-mods/dawnmine), [Dungeon World](https://www.curseforge.com/minecraft/mc-mods/dungeon-world), [Dwurdy Sharks](https://www.curseforge.com/minecraft/mc-mods/dwurdy-sharks), [HeapHammer](https://www.curseforge.com/minecraft/mc-mods/heaphammer), [ItemGraph](https://www.curseforge.com/minecraft/mc-mods/itemgraph), [Lifepath](https://www.curseforge.com/minecraft/mc-mods/lifepath), [Straja](https://www.curseforge.com/minecraft/mc-mods/straja).
