---
title: All commands
description: Every /gatehouse command on one page.
keywords: [command list, syntax, console, rcon, command block, help]
---

Commands work in the game, in the server console and over RCON. In the console leave out the slash. `/gatehouse` alone shows a short help.

## Decide

| Command | What it does |
|---|---|
| `/gatehouse approve <player> [reason]` | Let a player in |
| `/gatehouse deny <player> [reason]` | Turn a player away for now |
| `/gatehouse block <player> [reason]` | Take no more requests from a player |
| `/gatehouse undo <player>` | Take back an approval |
| `/gatehouse reopen <player>` | Look at a denied or blocked request again |
| `/gatehouse unblock <player>` | Lift a block without opening the old request |

Instead of the name you can use the number of a request, or its first 8 characters.

## Look

| Command | What it does |
|---|---|
| `/gatehouse requests` | Who is waiting |
| `/gatehouse requests <state> [page]` | `pending`, `approved`, `denied`, `blocked` or `all` |
| `/gatehouse show <player>` | One request in detail |
| `/gatehouse status` | Is everything working? |

## Discord and Telegram

| Command | What it does |
|---|---|
| `/gatehouse setup discord` | Connect Discord, step by step. The same with `telegram` |
| `/gatehouse setup status` | How far the setup is |
| `/gatehouse setup cancel discord` | Make an open code worthless |
| `/gatehouse admin list discord` | Who may decide there |
| `/gatehouse admin add discord <user id> <access>` | `view`, `decide` or `manage`. [More](../chat/people.md) |
| `/gatehouse admin remove discord <user id>` | Take that away |
| `/gatehouse provider status` | One word on the state of each chat |
| `/gatehouse provider test discord` | Send a test |

After `admin add` and `admin remove`, run `/gatehouse reload`.

## Settings

| Command | What it does |
|---|---|
| `/gatehouse config` | Every setting. `*` marks what you changed |
| `/gatehouse config list <group>` | One group, such as `requests`, `discord` or `text` |
| `/gatehouse config get <setting>` | What it does, its default and what it accepts |
| `/gatehouse config set <setting> <value>` | Change it. It counts at once |
| `/gatehouse config reset <setting>` | Back to the default |
| `/gatehouse config add <setting> <entry>` | Put one entry into a list |
| `/gatehouse config remove <setting> <entry>` | Take one entry out of a list |
| `/gatehouse reload` | Read the file again after you edited it |

Who may use what is on [Permissions](../servers/permissions.md).
