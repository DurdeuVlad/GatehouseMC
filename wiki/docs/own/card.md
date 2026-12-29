---
title: The request message
description: Lay out the message in Discord and Telegram yourself.
keywords: [request card, layout, discord message, telegram message, fields, custom, template]
---

The normal message shows everything Gatehouse knows. If that is too much, write your own:

```text
/gatehouse config set text.request.card {player} wants to play!\nTries: {attempts}\nStatus: {status}\nDecided by {staff}\nReason: {reason}
```

| Field | What it shows |
|---|---|
| `{player}` | Name |
| `{attempts}` | How often they tried |
| `{status}` | Waiting, approved, denied or blocked |
| `{staff}` | Who decided |
| `{reason}` | The reason, if there is one |
| `{identity}` | Is the account verified? [What that means](../servers/identity.md) |
| `{uuid}` | UUID |
| `{id}` | Number of the request |

A line whose fields are all empty is left out. That is why "Decided by" does not appear before somebody has decided.

If your server runs with `online-mode=false`, keep `{identity}`. It reminds your team that the name is not checked.

## The words for the status

```text
/gatehouse config set text.status.name.pending waiting
/gatehouse config set text.status.name.approved welcome
```

## Back to the normal message

```text
/gatehouse config reset text.request.card
```
