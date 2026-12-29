---
title: Data, backups, moving
description: What Gatehouse stores, where, and for how long.
keywords: [database, sqlite, privacy, gdpr, ip address, backup, move, transfer, delete, folder]
---

Everything is in one folder on the server: `config/gatehousemc`.

| File | What is in it |
|---|---|
| `config.json` | Your settings, and the bot tokens if you wrote them there |
| `SETTINGS.txt` | An explanation of every setting. Changes here do nothing |
| `lang` | [Your own texts](../own/texts.md) |
| `requests.sqlite` | Requests, decisions and blocks |

## What it knows about a player

The name, the UUID, when they tried to join, and what your team decided, with the reason. **It never stores an IP address.**

| What | How long |
|---|---|
| Requests and decisions | Always |
| Each single try to join | 30 days, [can be changed](settings.md#database-keepjoinattemptsdays) |
| Which messages were sent to Discord and Telegram | 7 days, [can be changed](settings.md#database-keepsentmessagesdays) |

When you use Discord or Telegram, the name and the UUID of the player are sent there.

## Backup and moving

Stop the server and copy the folder `config/gatehousemc`, together with the `whitelist.json` of the game. On another server, put both in the same places.

Do not share the folder while a bot token is in it.

## Start over

Stop the server and delete `requests.sqlite`, and also `requests.sqlite-wal` and `requests.sqlite-shm` if they are there. All requests and blocks are gone. The whitelist stays.
