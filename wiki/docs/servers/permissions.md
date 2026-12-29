---
title: Permissions
description: Who may see requests, decide and change settings.
keywords: [luckperms, permission, operator, op level, moderator, helper, node, group]
---

| Permission | Without a permission mod | Allows |
|---|---|---|
| `gatehousemc.view` | Operator level 2 | See requests and the status |
| `gatehousemc.decide` | Operator level 3 | Approve, deny, block and take back |
| `gatehousemc.manage` | Operator level 4 | Settings, reload, connect chats, choose who decides there |

## With LuckPerms

For moderators who may decide, but not change settings. Replace `moderator` with the name of your group:

```text
/lp group moderator permission set gatehousemc.view true
/lp group moderator permission set gatehousemc.decide true
```

The file of LuckPerms matters on NeoForge 1.21.1: [use 5.4.150](../faq.md#luckperms-turns-everybody-away).

## Without a permission mod

Change the operator level that is needed. This lets every operator of level 2 decide:

```text
/gatehouse config set minecraft.decisionPermissionLevel 2
```

There is one for each line of the table: `minecraft.viewPermissionLevel`, `minecraft.decisionPermissionLevel` and `minecraft.managePermissionLevel`.

## Command blocks

A command block has operator level 2. To let one change settings, set `minecraft.managePermissionLevel` to 2. Every operator of level 2 can then change settings too.

## Discord and Telegram

They have their own list of people. See [Who may decide there](../chat/people.md).
