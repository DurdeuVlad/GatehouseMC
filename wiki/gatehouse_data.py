"""Everything the wiki takes from Gatehouse itself.

Settings and texts come from the newest released version (the git tag), never
from the working tree, so the wiki does not describe something that nobody can
download yet. Set WIKI_REF to build another version.
"""
import html
import json
import re
import sys
from pathlib import Path

sys.path[:0] = [str(Path(__file__).parent / "shell")]
from base import Base  # noqa: E402

E = html.escape
LANG = "src/main/resources/assets/gatehousemc/lang"
GROUPS = {
    "general": "Language",
    "requests": "Requests",
    "minecraft": "Staff in the game",
    "buttons": "Buttons",
    "setup": "Connecting a chat",
    "routing": "Which chat",
    "discord": "Discord",
    "telegram": "Telegram",
    "database": "Database",
}
LANGUAGES = {
    "en_us": "English", "ro_ro": "Romanian", "de_de": "German", "es_es": "Spanish", "fr_fr": "French",
    "pt_br": "Brazilian Portuguese", "ru_ru": "Russian", "zh_cn": "Simplified Chinese",
}
SAMPLE = {"0": "Alex_Builds", "1": "825773fa", "2": "10"}


def rich(text):
    return re.sub(r"`([^`]+)`", r"<code>\1</code>", E(text, quote=False))


class Wiki(Base):
    ARCHIVE = ["README.md", LANG]
    LOGO = "assets/gatehousemc_logo.png"

    def __init__(self, root):
        super().__init__(root)
        self.texts = {Path(name).stem: json.loads(data) for name, data in self.tree.items()
                      if name.startswith(LANG) and name.endswith(".json")}
        self.en = self.texts["en_us"]
        self.settings = self.read_settings()
        unknown = {k.partition(".")[0] for k in self.settings if "." in k} - GROUPS.keys()
        if unknown or set(self.texts) - LANGUAGES.keys():
            raise SystemExit(f"{self.ref} has settings groups or languages without a name here: "
                             f"{unknown or set(self.texts) - LANGUAGES.keys()}")

    def read_settings(self):
        """The table "All settings" of the README. A test of the mod keeps it equal to the code."""
        rows = {}
        for line in self.tree["README.md"].decode("utf-8").partition("<b>All settings</b>")[2].splitlines():
            if line.startswith("| `"):
                key, value, words = [c.strip() for c in re.split(r"(?<!\\)\|", line)[1:4]]
                rows[key.strip("`")] = (value.strip("`"), words.replace("\\|", "|"))
        if len(rows) < 30:
            raise SystemExit(f"Could not read the settings table in README.md of {self.ref}")
        return rows

    def say(self, key, name="Alex_Builds", language="en_us"):
        words = {**SAMPLE, "0": name}
        return re.sub(r"\{(\d)\}", lambda m: words.get(m[1], m[0]), self.texts[language][key])

    def nav_icon(self, url):
        return None

    def home_picture(self, name):
        """A Blender picture when there is one, otherwise the screenshot."""
        own = self.root / f"content/pictures/{name}.webp"
        fallback = "05-welcome" if name == "gate-open" else "02-knock"
        return f"pictures/{name}.webp" if own.exists() else f"shots/{fallback}.webp"

    # ---- macros --------------------------------------------------------

    def m_setting_count(self, link):
        return str(len(self.settings))

    def m_text_count(self, link):
        return str(len(self.en))

    def m_language_table(self, link):
        rows = ""
        for code in sorted(self.texts, key=lambda c: (len(self.texts[c]) < len(self.en), LANGUAGES[c])):
            whole = len(self.texts[code]) >= len(self.en)
            rows += (f"<tr><td>{LANGUAGES[code]}</td><td><code>{code}</code></td>"
                     f"<td>{'Everything' if whole else 'What players read, and the buttons'}</td></tr>")
        return ("<table><thead><tr><th>Language</th><th>Code</th><th>What is translated</th></tr></thead>"
                f"<tbody>{rows}</tbody></table>")

    def m_settings(self, link, group):
        """One group of settings, each with an address of its own."""
        out = []
        for key, (value, words) in self.settings.items():
            if (key.partition(".")[0] if "." in key else "general") != group:
                continue
            words = words.replace("Allowed: from", "Allowed: from").replace("reject.unknown", "`text.reject.unknown`")
            words = words.replace("reject.pending", "`text.reject.pending`").replace("reject.closed", "`text.reject.closed`")
            only = "" if key not in ("discord.token", "telegram.token", "database.path", "minecraft.configCommand") \
                else "<span>only in the file</span>"
            out.append(f'<div class="setting" id="{key.replace(".", "-").lower()}"><h3><code>{key}</code></h3>'
                       f'<p>{rich(words)}</p><p class="meta">Default: <code>{E(value)}</code>{only}</p></div>')
        if not out:
            raise SystemExit(f"No settings in group {group}")
        return "".join(out)

    def m_screen(self, link, key, name="Alex_Builds", extra=""):
        """The screen a refused player sees, with the text of the released version."""
        text = self.say(key, name) if key in self.en else key
        body = "<br>".join(E(line) for line in (text + (("\n" + extra) if extra else "")).split("\n"))
        body = re.sub(r"\[(gold|green|white)\](.*?)\[/\]", r'<i class="\1">\2</i>', body)
        return (f'<div class="screen"><p class="fail">Failed to connect to the server</p><p>{body}</p>'
                f'<span class="back">Back to Server List</span></div>')

    def m_chat(self, link, *lines):
        """Game chat. [Approve] and friends get their colours; a first line with / is what was typed."""
        out = []
        for line in lines:
            css = ' class="cmd"' if line.startswith("/") else ""
            text = E(line)
            text = re.sub(r"\[(Approve|Deny|Block|Undo|Reopen|View)\]", r'<b class="\1">[\1]</b>', text)
            text = re.sub(r"\b(PENDING|APPROVED|DENIED|BLOCKED)\b", r'<b class="s-\1">\1</b>', text)
            if "wants to join" in line or "waiting." in line:
                text = f'<i class="gold">{text}</i>'
            out.append(f"<div{css}>{text}</div>")
        return f'<div class="chat">{"".join(out)}</div>'

    def m_card(self, link, status="PENDING", app="Discord", *extra):
        """A request in Discord or Telegram, drawn from the texts of the released version."""
        t = self.en
        lines = [t["request.title"], f'{t["request.player"]}: Alex_Builds',
                 f'{t["request.uuid"]}: e3dd11bd-c1cf-37d8-9de0-abcb98d0376b', t["request.identity"],
                 f'{t["request.attempts"]}: 2', f'{t["request.id"]}: 825773fa-23a4-4de9-a09b-1216df9a62ae',
                 f'{t["request.status"]}: {status}', *extra]
        buttons = {"PENDING": ("approve", "deny", "block")}.get(status, ())
        return (f'<figure class="message"><div><b>{E(app)}</b>{"<br>".join(E(x) for x in lines)}'
                + "<br>" + "".join(f'<span class="{b}">{t["button." + b]}</span>' for b in buttons)
                + "</div><figcaption>Drawn for this page, with the words of the mod.</figcaption></figure>")

    def m_all_texts(self, link, *starts):
        rows = "".join(f"<tr><td><code>text.{k}</code></td><td>{E(v) or 'empty'}</td></tr>".replace("\n", "<br>")
                       for k, v in self.en.items() if k.startswith(tuple(starts)))
        if not rows:
            raise SystemExit(f"No texts start with {starts}")
        return ("<table><thead><tr><th>Name</th><th>Original</th></tr></thead>"
                f"<tbody>{rows}</tbody></table>")
