---
title: All settings
description: What every setting does, and its default.
keywords: [config, configuration, config.json, options, default, change]
---

There are {{ setting_count() }} settings, and a new server needs none of them. Change one in the game or the console:

```text
/gatehouse config set requests.denialCooldownMinutes 60
/gatehouse config get requests.denialCooldownMinutes
/gatehouse config reset requests.denialCooldownMinutes
```

It counts at once and is saved in `config/gatehousemc/config.json`. You can also edit that file and run `/gatehouse reload`. The bot tokens and two more can only be changed there.

A value with several entries, such as `buttons.actions`, takes them with a space between: `approve deny`.

## Language

{{ settings("general") }}

## Requests

{{ settings("requests") }}

## Staff in the game

{{ settings("minecraft") }}

## Buttons

{{ settings("buttons") }}

## Connecting a chat

{{ settings("setup") }}

## Which chat

{{ settings("routing") }}

## Discord

{{ settings("discord") }}

## Telegram

{{ settings("telegram") }}

## Database

{{ settings("database") }}
