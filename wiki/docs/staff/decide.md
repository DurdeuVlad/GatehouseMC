---
title: Let a player in
description: Approve, deny or block a player, and what each one does.
keywords: [approve, accept someone, let in, cooldown, wait after denial, deny, reject, block, whitelist add, reason, button, click]
---

When somebody who is not on the whitelist tries to join, everybody on the team who is online gets a line in the chat:

{{ chat("Alex_Builds wants to join the server. [Approve] [Deny] [Block]") }}

{{ picture("watchroom", "Somebody is at the gate, and the team decides.", "A player looks down from the window of a gatehouse at another player waiting on the road") }}

Click, or type it. In the server console leave out the slash.

```text
/gatehouse approve Alex_Builds
/gatehouse deny Alex_Builds
/gatehouse block Alex_Builds
```

| | What happens | Can they ask again? |
|---|---|---|
| **Approve** | The name goes on the whitelist. The next try to join works | No need to |
| **Deny** | Not now | After 24 hours. [The time can be changed](../servers/settings.md#requests-denialcooldownminutes) |
| **Block** | No more requests from this name | Not until you [lift the block](undo.md) |

**Deny** is for "not today". **Block** is for people you never want to hear from again. The click on Block only writes the command for you, so you can add a reason and press Enter.

Gatehouse does not tell the player that you said yes. They have to try again, or you tell them.

## Give a reason

Write it after the name:

```text
/gatehouse deny Alex_Builds ask again after the event
```

Only your staff can see the reason. Players do not get to read it.

## The buttons

Nobody needs all three? Then hide some. The commands still work:

```text
/gatehouse config set buttons.actions approve deny
```

## Good to know

- You can only decide about somebody who has tried to join. For a friend who has never been there you can use the command of the game, `/whitelist add Alex_Builds`. Not with `online-mode=false`: there the game may write down the name in small letters, and that is somebody else. Let your friend try once, then approve.
- Names with unusual characters, such as those of Bedrock players, need quotes: `/gatehouse approve ".Steve"`.
- A block is not a ban. A player who is already on the whitelist can still play. For that, use `/ban`.
- On Fabric for Minecraft 26.1.2 and 26.3 the game shows its own window with "Run Command" after a click in the chat. If you type the command, that window does not come.
