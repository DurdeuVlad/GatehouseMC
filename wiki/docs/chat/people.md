---
title: Who may decide there
description: Let more people press the buttons in Discord or Telegram.
keywords: [admin add, discord role, user id, moderator, access, decide, manage, view, principal]
---

Whoever entered the setup code is the first manager. Nobody else can press a button until you add them. Permissions from the game, such as those of LuckPerms, do not count in Discord and Telegram.

| Access | May |
|---|---|
| `view` | See requests and the status |
| `decide` | Also approve, deny, block and take back |
| `manage` | Also add and remove people, connect chats and reload |

## Add one person

In the game or the console:

```text
/gatehouse admin add discord 123456789012345678 decide
/gatehouse reload
```

For Telegram:

```text
/gatehouse admin add telegram 5551234 decide
/gatehouse reload
```

The number is the ID of the user, not the name.

- **Discord:** switch on the developer mode in the Discord settings, right click the person and copy the ID.
- **Telegram:** Telegram does not show it. Bots such as @userinfobot tell people their own number.

## Add a whole Discord role

Type this **in Discord**, as a manager. Put `role:` in front of the ID of the role:

```text
/gatehouse admin add provider:discord principal:role:123456789012345678 access:decide
/gatehouse reload
```

In the game, version 1.6.1 refuses this command because of the colon. If you cannot use Discord for it, write the role into `config/gatehousemc/config.json`, under `discord`, and run `/gatehouse reload`:

```json
"principals": [
  { "kind": "USER", "id": "123456789012345678", "access": "MANAGE" },
  { "kind": "ROLE", "id": "876543210987654321", "access": "DECIDE" }
]
```

Keep the entries that are already there. Somebody with several roles gets the strongest access of them.

## See and remove

```text
/gatehouse admin list discord
/gatehouse admin remove discord 123456789012345678
/gatehouse reload
```

The last manager cannot be removed from inside the chat, so nobody locks everybody out by accident. In the game it works.
