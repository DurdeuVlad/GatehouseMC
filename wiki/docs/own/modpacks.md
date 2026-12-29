---
title: For modpack makers
description: Ship Gatehouse with your own settings and texts.
keywords: [modpack, server pack, license, defaults, config, ship, preset]
---

You may put Gatehouse into any modpack or server pack. The license is MIT.

It belongs into the **server pack**. Players do not need it, and it adds no blocks, items or recipes.

## Ship your settings

Put these into the server pack:

| File | What for |
|---|---|
| `config/gatehousemc/config.json` | Settings. Write down only what you want to change. Everything else has its default |
| `config/gatehousemc/lang/en_us.json` | Your own texts. Again, only the ones you change |

For example a `config.json` that lets operators of level 2 decide and takes at most 50 requests:

```json
{
  "minecraft": { "decisionPermissionLevel": 2 },
  "requests": { "maxPendingRequests": 50 }
}
```

Do **not** ship `requests.sqlite` or a bot token.

## Tell the owners of servers

Gatehouse does nothing while the whitelist is off. Set `white-list=true` in the `server.properties` of your pack, or write it into your guide.

## Beside other mods

Its libraries for the database and for Discord are private, so they do not clash with the ones other mods bring. It was tested on a server beside 192 other mods. The code for Discord and Telegram is only loaded when a server owner switches it on.

## For hosts

`"configCommand": false` under `minecraft` in the file switches off changes by command. The file is then the only way.
