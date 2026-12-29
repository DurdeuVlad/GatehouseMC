---
title: Other languages
description: Choose a language, or add your own.
keywords: [translation, german, spanish, french, russian, chinese, portuguese, romanian, lang]
---

```text
/gatehouse config set language de_de
```

One language counts for everybody on the server. It does not follow the language of each player.

{{ language_table() }}

{{ screen("Whitelist-Anfrage für Alex_Builds gesendet. Sobald das Serverteam sie annimmt, kannst du beitreten.") }}

The first line and the button come from the game of the player, in their language.

## Your language is not there

1. Copy `config/gatehousemc/lang/defaults/en_us.json` to `config/gatehousemc/lang` and give it the code of your language, for example `pl_pl.json`.
2. Translate the texts on the right side. Leave the names on the left and marks such as `{0}` as they are.
3. Use it:

```text
/gatehouse config set language pl_pl
```

Lines that are missing are shown in English, so you can start with the ones that begin with `reject.`. Would others like it too? [Send it to us on GitHub](https://github.com/DurdeuVlad/GatehouseMC/issues).
