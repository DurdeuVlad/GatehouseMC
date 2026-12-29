---
template: home.html
title: Gatehouse Wiki
description: Turn "You are not whitelisted" into a request your staff can answer in game, on Discord or on Telegram.
---

## What do you want to do?

<div class="answers" markdown="1">
<section class="answer" markdown="1">
### I run a server

One file in the `mods` folder and `white-list=true`. There is nothing to set up after that.

[Install it](servers/index.md)
</section>
<section class="answer" markdown="1">
### I approve players

Click a button in the chat, or type `/gatehouse approve` and the name. A wrong click can be taken back.

[Let a player in](staff/decide.md)
</section>
<section class="answer" markdown="1">
### I am never online when they ask

Get every request on your phone, with the same buttons.

[Connect Discord](chat/discord.md) or [Telegram](chat/telegram.md)
</section>
</div>

## I want to join a server and it says "request submitted"

You did it right. The request is sent, and there is nothing to install or fill in. Wait until somebody on the server's team says yes, then connect again. What the other messages mean is on [What the player reads](staff/player.md).

## Good to know

- **The normal whitelist stays in charge.** Approving a player puts them into the `whitelist.json` of the game. Remove Gatehouse one day and everybody who was let in stays let in.
- **It never stores an IP address.**
- **Names are not proof.** On a server with `online-mode=false` anybody can use any name. [Read this first](servers/identity.md) if yours is one.
