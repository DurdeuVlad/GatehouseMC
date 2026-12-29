---
title: Changed your mind?
description: Take back an approval, a denial or a block.
keywords: [undo, unban, wrong person approved, accidentally, reopen, unblock, mistake, wrong button, remove from whitelist, revoke, kick]
---

| You did | Take it back with | After that |
|---|---|---|
| **Approve** | `/gatehouse undo <player>` | The name is off the whitelist, and the request waits again |
| **Deny** | `/gatehouse reopen <player>` | The request waits again, and you can approve it |
| **Block** | `/gatehouse reopen <player>` | The block is gone, and the request waits again |
| **Block** | `/gatehouse unblock <player>` | The block is gone. The old request stays in the list as blocked, and the next try to join makes a new one |

In the chat, the lines of `/gatehouse requests all` have buttons for this.

{{ picture("undo", "The gate comes down again, but whoever is inside stays inside.", "A player stands inside while a second one lowers the gate behind them") }}

!!! warning "Undo does not throw anybody out"
    A player who is online stays online until they leave. To end it now, add the command of the game: `/kick Alex_Builds`.

## Approve somebody you denied

Open the request again first, then approve:

```text
/gatehouse reopen Alex_Builds
/gatehouse approve Alex_Builds
```

Without the first line you get this answer:

{{ chat("/gatehouse approve Alex_Builds", "Cannot approve Alex_Builds because request 825773fa is DENIED. Use /gatehouse reopen Alex_Builds first when applicable.") }}

If the player is already **approved**, the same answer still speaks of `reopen`. Use `/gatehouse undo` in that case.

## In Discord and Telegram

After a decision there is a button to take it back: **Undo** after an approval, **Reopen** after a denial or a block.
