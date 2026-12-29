---
title: Connect Discord
description: Requests in a Discord channel, with buttons. You need five minutes and no ID.
keywords: [discord bot, token, channel, setup, bind, code, role ping, embed, dm]
---

{{ card("PENDING", "Your bot") }}

## 1. Make a bot

1. Open the [Discord developer page](https://discord.com/developers/applications) and create an application. Its name is the name of the bot.
2. Under **Bot**, get the token and copy it. It is a password: whoever has it controls the bot.

## 2. Give the token to Gatehouse

Open `config/gatehousemc/config.json` on the server. Find `discord` and fill in these two:

```json
"enabled": true,
"token": "your token"
```

The token can also come from an environment variable: write `"${DISCORD_TOKEN}"`. Then, in the game or the console:

```text
/gatehouse reload
/gatehouse setup discord
```

## 3. Choose the channel

The answer has a link and a code.

1. Open the link and add the bot to your Discord server.
2. Go to the channel that should get the requests. Type `/gatehouse setup bind` there and enter the code.

Done. The code works once and for 10 minutes. **Whoever enters it can manage Gatehouse from Discord**, so do it yourself. To let more people decide, see [Who may decide there](people.md).

Choose a channel that only your staff can see. A request shows the name and the UUID of the player.

## Approve from your phone

Press a button, then **Confirm**. The second press is there because phones live in pockets. If you do not want it:

```text
/gatehouse config set buttons.confirm false
```

The commands work in Discord too, as `/gatehouse approve`, `/gatehouse requests` and so on. Only [settings](../servers/settings.md) cannot be changed from there.

## Make it louder, or prettier

| You want | Command |
|---|---|
| Mention a role under every new request | `/gatehouse config set discord.pingRoleId <role id>` |
| A card with a coloured edge | `/gatehouse config set discord.coloredCards true` |
| No extra message after a decision | `/gatehouse config set discord.replyAfterDecision false` |
| Your own words | [The request message](../own/card.md) |

The role must allow everybody to mention it. The coloured cards need the bot permission "Embed Links". For an ID, switch on the developer mode in Discord, right click the role and copy it.

## Move to another channel

Run `/gatehouse setup discord` again and enter the new code in the new channel.

## It does not work?

| Problem | What to do |
|---|---|
| `/gatehouse status` says the token is refused | Copy it again, without spaces. After a new token, run `/gatehouse reload` |
| `/gatehouse` does not show up in Discord | Add the bot with the link of the setup command. Restart Discord if it still shows the old list |
| "I cannot write in this channel" | Allow the bot to see the channel and to send messages. Use a normal text channel. The code still works |
| "That code is not valid any more" | Get a new one with `/gatehouse setup discord` |
| Discord was down | Do nothing. Gatehouse connects again by itself and sends what was waiting |
