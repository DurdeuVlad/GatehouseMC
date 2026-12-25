<p align="center">
  <img src="assets/gatehousemc_logo.png" alt="GatehouseMC logo" width="240">
</p>

# GatehouseMC

<p align="center">
  <a href="https://www.curseforge.com/minecraft/mc-mods/gatehousemc"><img src="https://img.shields.io/badge/CurseForge-Download-F16436?logo=curseforge&logoColor=white" alt="Download on CurseForge"></a>
  <a href="https://github.com/DurdeuVlad/GatehouseMC/releases/latest"><img src="https://img.shields.io/github/v/release/DurdeuVlad/GatehouseMC?color=brightgreen&label=Release" alt="Latest GitHub release"></a>
  <img src="https://img.shields.io/badge/Minecraft-1.20.1%20%7C%201.21.1%20%7C%2026.1.2%20%7C%2026.3-brightgreen.svg" alt="Minecraft 1.20.1, 1.21.1, 26.1.2 and 26.3">
  <img src="https://img.shields.io/badge/Loaders-Fabric%20%7C%20Forge%20%7C%20NeoForge-blue.svg" alt="Fabric, Forge, and NeoForge">
  <img src="https://img.shields.io/badge/Side-Server--Only-orange.svg" alt="Server-side only">
  <img src="https://img.shields.io/badge/License-MIT-green.svg" alt="MIT License">
</p>

Gatehouse turns "you are not whitelisted" into a request your staff can answer. A player who is not on the whitelist tries to join, Gatehouse saves a request, and staff approve or deny it in game, from the console, or with a button in Discord or Telegram. The player reconnects and plays.

Players install nothing. Minecraft's own `whitelist.json` stays in charge, so removing the mod breaks nothing.

## Install

| Minecraft | Loader | Java |
| --- | --- | --- |
| 26.3 | Fabric Loader 0.19.3 or newer, with Fabric API | 25 |
| 26.3 | NeoForge 26.3.0.76 or newer | 25 |
| 26.1.2 | Fabric Loader 0.18.4 or newer, with Fabric API | 25 |
| 26.1.2 | NeoForge 26.1.2.71 or newer | 25 |
| 1.21.1 | Fabric Loader 0.15.11 or newer, with Fabric API | 21 |
| 1.21.1 | NeoForge 21.1.1 or newer | 21 |
| 1.20.1 | Fabric Loader 0.14.21 or newer, with Fabric API | 17 |
| 1.20.1 | Forge 47.1.3 or newer | 17 |

1. Put the jar for your loader and Minecraft version in the server's `mods/` folder. Download it from [CurseForge](https://www.curseforge.com/minecraft/mc-mods/gatehousemc) or [GitHub](https://github.com/DurdeuVlad/GatehouseMC/releases/latest).
2. Set `white-list=true` in `server.properties`.
3. Start the server.

That is all. When someone is turned away, online staff see a message with buttons to approve or deny. Staff who were offline are told how many players are waiting when they join.

It works with `online-mode=true`, with `online-mode=false`, and behind a proxy such as Velocity or Geyser with Floodgate. Gatehouse whitelists the UUID the server gave the player.

## Commands

| Command | What it does |
| --- | --- |
| `/gatehouse requests [pending\|approved\|denied\|blocked\|all] [page]` | Who is waiting |
| `/gatehouse show <player>` | One request in detail |
| `/gatehouse approve <player> [reason]` | Let a player in |
| `/gatehouse deny <player> [reason]` | Turn a player away for now (24 hours by default) |
| `/gatehouse block <player> [reason]` | Ignore every future request from a player |
| `/gatehouse unblock <player>` | Lift a block |
| `/gatehouse undo <player>` | Take back an approval |
| `/gatehouse reopen <player>` | Review a denied or blocked request again |
| `/gatehouse status` | Check that everything works |
| `/gatehouse reload` | Read the config file again, no restart needed |
| `/gatehouse setup discord` or `telegram` | Connect a chat, see below |

Put quotes around names with unusual characters, for example `/gatehouse approve ".Steve"`.

## Connect Discord or Telegram

Run `/gatehouse setup discord` (or `telegram`) and follow the two steps it prints.

1. Create a bot and put its token in `config/gatehousemc/config.json`, then run `/gatehouse reload`:

   ```json
   "discord": { "enabled": true, "token": "${DISCORD_TOKEN}" }
   ```

   `${DISCORD_TOKEN}` reads an environment variable. You can also paste the token itself.
2. Run the setup command again. It gives you a link and a code that works once, for 10 minutes. In Discord, type `/gatehouse setup bind` in the channel that should get the requests. In Telegram, open the link.

Gatehouse saves that chat and makes you a manager. You never need to look up a channel or user ID. To let more people decide, use `/gatehouse admin add discord <user id> decide`, then `/gatehouse reload`.

If Discord or Telegram is down, requests wait and are sent later. Gatehouse reconnects by itself.

## Who may do what

| Permission | Default operator level | Allows |
| --- | --- | --- |
| `gatehousemc.view` | 2 | See requests and status |
| `gatehousemc.decide` | 3 | Approve, deny, block, undo |
| `gatehousemc.manage` | 4 | Reload, setup, manage chat admins |

LuckPerms and other permission mods can grant these. Without one, the operator levels apply. Change them under `minecraft` in the config.

## Configuration

`config/gatehousemc/config.json` is created on the first start. The options you are most likely to change:

| Option | Default | Meaning |
| --- | --- | --- |
| `language` | `en_us` | `en_us` and `ro_ro` are complete. `de_de`, `es_es`, `fr_fr`, `pt_br`, `ru_ru` and `zh_cn` cover what players see and the buttons; the rest falls back to English. |
| `minecraft.notifyStaff` | `true` | Tell staff in game about new requests |
| `requests.denialCooldownMinutes` | `1440` | How long a denied player waits before asking again |
| `requests.maxPendingRequests` | `500` | Upper limit for open requests |
| `routing.mode` | `PRIMARY_FALLBACK` | Send to the first chat that works. `FANOUT` sends to all of them. |

If the file has a mistake, the server still starts, the normal whitelist still works, and `/gatehouse status` says what to fix.

## Good to know

- With `online-mode=false`, Minecraft does not check who owns a name. Approving `Alice` lets in anyone who joins as `Alice`.
- On Fabric for Minecraft 26.1.2 and 26.3, Minecraft asks staff to press "Run Command" after they click a button in chat. Typing the command skips that screen.
- Gatehouse stores names, UUIDs, attempts and decisions in `config/gatehousemc/requests.sqlite`. It never stores IP addresses.
- Discord and Telegram code loads only when you turn it on.
- Minecraft itself can freeze when many refused players connect at the same instant, with or without Gatehouse. If bots hammer your server, limit new connections at your firewall or proxy.

## Build

```text
./gradlew build --max-workers=2                        # Every Fabric and NeoForge jar, Java 25
gradle -PenableForge :platform-forge:build             # Forge 1.20.1, Gradle 8.8 and Java 17
```

See [`docs/TESTING.md`](docs/TESTING.md) for the real-server tests, [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for the design, [`docs/DECISION.md`](docs/DECISION.md) for the reasons behind it, and [`CONTRIBUTING.md`](CONTRIBUTING.md) to help.

Found a bug? [Open an issue](https://github.com/DurdeuVlad/GatehouseMC/issues).
