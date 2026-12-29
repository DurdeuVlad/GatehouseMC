# The Gatehouse wiki

Made for <https://durdeuvlad.github.io/GatehouseMC/>. A push to `main` that touches the wiki, or a new
release, builds and publishes it (`.github/workflows/wiki.yml`). A pull request only builds it.

## Build it on your computer

```
pip install -r wiki/requirements.txt
cd wiki
mkdocs serve
```

Then open <http://127.0.0.1:8000/GatehouseMC/>. You need the git tags: `git fetch --tags`.

The build stops on a dead link, a missing picture, a heading that does not exist, or an em dash.

## Where things are

| Path | What it is |
|---|---|
| `docs/` | the pages |
| `content/pictures/` | pictures made in Blender (`.webp`, 1280 by 720). `gate-closed.webp` and `gate-open.webp` replace the pictures on the front page |
| `gatehouse_data.py` | reads settings and texts, draws the chat, the screen of a refused player and the message in Discord |
| `brand/`, `templates/` | the looks: a castle wall in daylight, an iron gate, the chat of the game |
| `shell/` | search, menu, page layout, checks. The same in the wikis of all Dwurdy mods |

## It describes the released version

Settings come from the table in `README.md` and texts from `lang/*.json`, both of the newest `vX.Y.Z` tag. The
other pages are written by hand: read the changelog and correct them at every release. To preview the
next version: `WIKI_REF=HEAD mkdocs serve`.

Written for 1.6.1 and to be checked at the next release: `admin add discord role:<id>` cannot be typed in
the game (`chat/people.md`), and `config list text` says "No requests found" when no text was changed (`own/texts.md`).
