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

## At every release: the version history

`/history/` shows players what each version has, what came later and what is broken in it. It is made from
`versions.txt`; how to write an entry stands at the top of that file.

1. Write the entry of the new version from its release notes, one per version number, and leave the date empty. It stays
   hidden until the tag exists. A tag without an entry only gets a link to its release notes, and the build says so.
2. If a version is only for one Minecraft version, or a line only true there, start the line with `[1.20.1]`.
3. Go through the `?` lines at the top: a problem that is fixed now becomes a `!` line of the new version, one that was
   found becomes a new `?` line.
