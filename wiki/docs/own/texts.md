---
title: Change the texts
description: Say it in your own words, with colours.
keywords: [message, reword, colour, color codes, custom text, translate, disconnect screen, line break]
---

Every text that players and staff read can be changed:

```text
/gatehouse config set text.reject.unknown &6Hello {0}!\n&fWe got your request. Ask on discord.gg/example
```

{{ screen("[gold]Hello Alex_Builds![/]\n[white]We got your request. Ask on discord.gg/example[/]") }}

It counts at once. Back to the original:

```text
/gatehouse config reset text.reject.unknown
```

## What you can write

| Write | You get |
|---|---|
| `{0}` | The name of the player. In the text for a denied player, it is the time that is left |
| `\n` | A new line |
| `&0` to `&9`, `&a` to `&f` | A colour, for example `&6` gold, `&a` green, `&c` red, `&f` white |
| `&l` `&o` `&n` | Bold, italic, underlined |
| `&r` | Back to normal |

Colours are for what players see when they are turned away.

## What players read

{{ all_texts("reject.") }}

When each one appears is on [What the player reads](../staff/player.md).

## What staff read

{{ all_texts("staff.", "button.", "status.name.") }}

There are {{ text_count() }} texts in all. Type `/gatehouse config get text.` and press Tab to see their names. `/gatehouse config list text` shows the ones you changed. When it says "No requests found", you have not changed any.

## In a file

Your changes are in `config/gatehousemc/lang/en_us.json`, or the file of your language. The folder `lang/defaults` beside it has every original to copy from. Gatehouse renews that folder, but never touches your file. After editing, run `/gatehouse reload`.
