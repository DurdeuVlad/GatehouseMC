---
title: Other languages
description: Choose a language, or add your own.
keywords: [translation, german, spanish, french, russian, chinese, portuguese, romanian, lang]
---

```text
/gatehouse config set language de_de
```

One language counts for everybody on the server.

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

Missing lines are shown in English. What players read begins with `reject.`. You can [send us your language on GitHub](https://github.com/DurdeuVlad/GatehouseMC/issues).
