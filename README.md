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

**[Read the wiki](https://durdeuvlad.github.io/GatehouseMC/)**: step by step setup for Discord and Telegram, commands and settings.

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
| `/gatehouse deny <player> [reason]` | Turn a player away for now (24 hours, unless you change it) |
| `/gatehouse block <player> [reason]` | Ignore every future request from a player |
| `/gatehouse unblock <player>` | Lift a block |
| `/gatehouse undo <player>` | Take back an approval |
| `/gatehouse reopen <player>` | Review a denied or blocked request again |
| `/gatehouse status` | Check that everything works |
| `/gatehouse config` | See and change every setting and text, see [Make it your own](#make-it-your-own) |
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

LuckPerms and other permission mods can grant these. Without one, the operator levels apply. Change them with `/gatehouse config set minecraft.decisionPermissionLevel 2`, for example.

## Make it your own

Everything below works without touching code. Nothing changes until you change it: a new install and an updated server behave like before.

### Settings

Change a setting in the game, from the server console or in a command block. It is saved to the file and counts at once.

| Command | What it does |
| --- | --- |
| `/gatehouse config` | Every setting. `*` marks what this server changed |
| `/gatehouse config list <group>` | One group, for example `discord` or `text` |
| `/gatehouse config get <setting>` | What it does, its default and what it accepts |
| `/gatehouse config set <setting> <value>` | Change it |
| `/gatehouse config reset <setting>` | Back to the default |
| `/gatehouse config add <setting> <entry>`, `config remove ...` | One entry of a list |

These commands need `gatehousemc.manage`. Command blocks have operator level 2, so they need `minecraft.managePermissionLevel` 2, which also lets every level 2 operator change settings. Nobody can change settings from Discord or Telegram.

Or edit `config/gatehousemc/config.json` and run `/gatehouse reload`. Modpack makers can ship that file and the `lang` folder; a setting that is missing has its default. `SETTINGS.txt` in the same folder explains every setting. If the file has a mistake, the server still starts, the normal whitelist still works, and `/gatehouse status` says what to fix.

<details>
<summary><b>All settings</b></summary>

| Setting | Default | What it does |
| --- | --- | --- |
| `language` | `en_us` | Language of every text. Complete: en_us, ro_ro. Players' texts and buttons: de_de, es_es, fr_fr, pt_br, ru_ru, zh_cn. Any other code works with your own file in the lang folder. |
| `requests.acceptNew` | `true` | Players who are not on the whitelist may ask to join. Off: they read the text reject.closed instead. Requests that already wait can still be answered. |
| `requests.ignoredNames` | empty | Names that never create a request, for example server scanners. `*` stands for any characters: `Bot*`. |
| `requests.denialCooldownMinutes` | `1440` | How long a denied player waits before asking again, in minutes. 0: no waiting. |
| `requests.supportMessage` | empty | A last line for players who are turned away, for example your Discord invite. Not shown on new and waiting requests; for those, change the texts reject.unknown and reject.pending. |
| `requests.maxPendingRequests` | `500` | How many requests can wait at the same time. More players are asked to come back later. |
| `requests.newRequestRatePerMinute` | `30` | How many new requests are accepted per minute, against floods of bots. |
| `requests.newRequestBurst` | `10` | How many new requests are accepted at once before the limit per minute counts. |
| `requests.attemptCoalesceSeconds` | `5` | Repeated tries of one player within this time are saved together, in seconds. Allowed: from 1 to 60. |
| `requests.providerRefreshSeconds` | `30` | How often the number of tries in a Discord or Telegram message may change, in seconds. Allowed: from 1 to 3600. |
| `requests.queueCapacity` | `2000` | How many tries can wait to be saved. Leave it unless the server log asks for more. |
| `minecraft.viewPermissionLevel` | `2` | Operator level to see requests, when no permission mod decides about gatehousemc.view. Allowed: from 0 to 4. |
| `minecraft.decisionPermissionLevel` | `3` | Operator level to approve, deny and block, when no permission mod decides about gatehousemc.decide. Allowed: from 0 to 4. |
| `minecraft.managePermissionLevel` | `4` | Operator level to change settings, when no permission mod decides about gatehousemc.manage. Allowed: from 0 to 4. |
| `minecraft.notifyStaff` | `true` | Tell staff in the game about new requests. |
| `minecraft.remindStaffOnJoin` | `true` | Tell staff how many requests wait when they join. Needs notifyStaff. |
| `minecraft.requestsPerPage` | `10` | How many requests /gatehouse requests shows on one page. Allowed: from 1 to 25. |
| `minecraft.configCommand` | `true` | Settings can be changed with /gatehouse config. Off: only by editing the file. |
| `buttons.confirm` | `true` | Ask again before a button in Discord or Telegram does something. Off: one press is enough. |
| `buttons.confirmSeconds` | `60` | How long that question can be answered, in seconds. Allowed: from 10 to 3600. |
| `buttons.actions` | `approve, deny, block` | The buttons under a new request, in the game, Discord and Telegram. The commands always work. Allowed: a list of approve, deny, block. |
| `setup.codeMinutes` | `10` | How long a code from /gatehouse setup works, in minutes. Allowed: from 1 to 1440. |
| `routing.mode` | `PRIMARY_FALLBACK` | PRIMARY_FALLBACK: send to the first chat in providers that works. FANOUT: send to all of them. Allowed: one of PRIMARY_FALLBACK, FANOUT. |
| `routing.providers` | `discord, telegram` | The chats to use, first choice first. Allowed: a list of discord, telegram. |
| `discord.enabled` | `false` | Use Discord. Needs a token. |
| `discord.token` | empty | The bot token, or ${NAME} to read it from an environment variable. |
| `discord.guildId` | empty | The Discord server. /gatehouse setup discord fills it in. Allowed: a Discord ID of 17 to 20 digits, or empty. |
| `discord.channelId` | empty | The channel for requests. /gatehouse setup discord fills it in. Allowed: a Discord ID of 17 to 20 digits, or empty. |
| `discord.dmUserId` | empty | Send requests to this user instead of a channel. Allowed: a Discord ID of 17 to 20 digits, or empty. |
| `discord.pingRoleId` | empty | Mention this role under every new request. The role must allow being mentioned. Allowed: a Discord ID of 17 to 20 digits, or empty. |
| `discord.coloredCards` | `false` | Show requests as a card with a colored edge: yellow waits, green approved, red denied or blocked. The bot needs the Embed Links permission. |
| `discord.replyAfterDecision` | `true` | Reply to the request after a decision, with a button to take it back. Off: the button sits on the request itself. |
| `telegram.enabled` | `false` | Use Telegram. Needs a token. |
| `telegram.token` | empty | The bot token, or ${NAME} to read it from an environment variable. |
| `telegram.chatId` | empty | The chat for requests. /gatehouse setup telegram fills it in. Allowed: a number, or empty. |
| `telegram.topicId` | `0` | The topic for requests, in a group with topics. 0: the general one. |
| `telegram.silent` | `false` | Send requests without a sound. |
| `database.keepSentMessagesDays` | `7` | How long the record of messages sent to Discord and Telegram is kept, in days. Allowed: from 1 to 3650. |
| `database.keepJoinAttemptsDays` | `30` | How long the log of single tries to join is kept, in days. Requests and decisions are always kept. Allowed: from 1 to 3650. |
| `database.busyTimeoutMs` | `5000` | How long to wait for the database when another program uses it, in milliseconds. |
| `database.path` | `requests.sqlite` | The database file, inside this folder unless it is a full path. A change needs a restart. |

Bot tokens and `database.path` can only be changed in the file, and commands never show a token. `minecraft.configCommand: false` in the file switches off changes by command, for hosts that manage the file themselves.

Who may decide in a chat is not in this table. Use `/gatehouse admin list discord`, `admin add` and `admin remove`.

</details>

### Texts

Reword anything players and staff read, in any language:

```text
/gatehouse config set text.reject.unknown &6Hello {0}!\n&fWe got your request. Ask on discord.gg/example
/gatehouse config list text
/gatehouse config reset text.reject.unknown
```

- `\n` starts a new line. `{0}` is filled in by Gatehouse, here with the player's name.
- `&a` to `&f`, `&0` to `&9`, `&l` (bold), `&o` (italic), `&n` (underlined) and `&r` (normal) color what players see when they are turned away.
- The changed texts are in `config/gatehousemc/lang/<language>.json`. `lang/defaults/` has every original text to copy from. Gatehouse refreshes that copy, never your own file.
- For a language Gatehouse does not have, write `lang/<your code>.json` and set `language` to that code. Missing lines are English.

The text `request.card` is the whole request message in Discord and Telegram. It is empty, which means the normal message. To lay it out yourself:

```text
/gatehouse config set text.request.card {player} wants to play!\nTries: {attempts}\nStatus: {status}\nDecided by {staff}\nReason: {reason}
```

The fields are `{player}`, `{uuid}`, `{identity}`, `{attempts}`, `{id}`, `{status}`, `{staff}` and `{reason}`. A line whose fields are all empty is left out, so an open request shows no "Decided by". The words for the status are the texts `status.name.pending`, `status.name.approved` and so on.

## Good to know

- With `online-mode=false`, Minecraft does not check who owns a name. Approving `Alice` lets in anyone who joins as `Alice`.
- On Fabric for Minecraft 26.1.2 and 26.3, Minecraft asks staff to press "Run Command" after they click a button in chat. Typing the command skips that screen.
- Gatehouse stores names, UUIDs, attempts and decisions in `config/gatehousemc/requests.sqlite`. It never stores IP addresses.
- Discord and Telegram code loads only when you turn it on.
- LuckPerms on NeoForge 1.21.1: use 5.4.150. The older 5.4.140 turns every player away by itself, with or without Gatehouse.
- Minecraft itself can freeze when many refused players connect at the same instant, with or without Gatehouse. If bots hammer your server, limit new connections at your firewall or proxy.

## Build

```text
./gradlew build --max-workers=2                        # Every Fabric and NeoForge jar, Java 25
gradle -PenableForge :platform-forge:build             # Forge 1.20.1, Gradle 8.8 and Java 17
```

See [`docs/TESTING.md`](docs/TESTING.md) for the real-server tests, [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for the design, [`docs/DECISION.md`](docs/DECISION.md) for the reasons behind it, and [`CONTRIBUTING.md`](CONTRIBUTING.md) to help.

Found a bug? [Open an issue](https://github.com/DurdeuVlad/GatehouseMC/issues).
