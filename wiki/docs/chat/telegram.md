---
title: Connect Telegram
description: Requests in a Telegram chat or group, with buttons.
keywords: [telegram bot, botfather, token, group, topic, silent, setup, code]
---

{{ card("PENDING", "Your bot") }}

## 1. Make a bot

Write `/newbot` to [@BotFather](https://t.me/BotFather) in Telegram and answer two questions. You get a token. It is a password: whoever has it controls the bot.

## 2. Give the token to Gatehouse

Open `config/gatehousemc/config.json` on the server. Find `telegram` and fill in these two:

```json
"enabled": true,
"token": "your token"
```

The token can also come from an environment variable: write `"${TELEGRAM_TOKEN}"`. Then, in the game or the console:

```text
/gatehouse reload
/gatehouse setup telegram
```

## 3. Open the link

The answer has two links: one for a private chat with the bot, one for a group. Open the one you want. The link works once and for 10 minutes. **Whoever opens it can manage Gatehouse from Telegram**, so do it yourself.

To let more people decide, see [Who may decide there](people.md).

## Approve from your phone

Press a button, then **Confirm**. Afterwards a button lets you take it back.

You can also write commands to the bot, for example `/gatehouse approve Alex_Builds` or `/gatehouse requests`. Only [settings](../servers/settings.md) cannot be changed from there.

## Quieter, or into one topic

| You want | Command |
|---|---|
| No sound | `/gatehouse config set telegram.silent true` |
| Requests in one topic of a group | `/gatehouse config set telegram.topicId <number>` |
| Back to the general topic | `/gatehouse config set telegram.topicId 0` |
| Your own words | [The request message](../own/card.md) |

The number of a topic is in the link to a message of that topic: in `t.me/c/1234567890/42/57`, the topic is 42.

## It does not work?

| Problem | What to do |
|---|---|
| `/gatehouse status` says the token is refused | Copy it again, without spaces. Then run `/gatehouse reload` |
| Pressing a button says "Not authorized" | This person may not decide yet. [Add them](people.md) |
| "That code is not valid any more" | Get a new link with `/gatehouse setup telegram` |
| The group got new features and requests stopped | Telegram can give a group a new number when it grows. Run `/gatehouse setup telegram` again |
| Telegram was down | Do nothing. Gatehouse connects again by itself and sends what was waiting |
