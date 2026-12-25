"""Turns the Markdown files in chapters/ into the playbook's HTML.

Extra syntax on top of normal Markdown:
  [[2026]] [[2027]] [[MEASURED]] [[START]]   small coloured labels
  :::warn / :::good / :::rule / :::box ... :::   coloured boxes
  !FIG:name                                   a diagram from figures.py
  §36 or §36.1                                becomes a link to that section
"""
import html
import re
from pathlib import Path

import markdown
from pygments import highlight
from pygments.formatters import HtmlFormatter
from pygments.lexers import get_lexer_by_name

from figures import FIGURES

HERE = Path(__file__).parent
BADGES = {"2026": "b26", "2027": "b27", "MEASURED": "bm", "START": "bs"}
_formatter = HtmlFormatter(nowrap=True, classprefix="k-")


def code_block(code, language="java"):
    """A highlighted code block."""
    code = code.strip("\n")
    tag = '<pre class="whole">' if code.count("\n") < 28 else "<pre>"     # short blocks are never split
    if language == "text":
        return tag + html.escape(code) + "</pre>"
    return tag + highlight(code, get_lexer_by_name(language), _formatter).rstrip("\n") + "</pre>"


def render(name):
    """HTML for one file of chapters/."""
    text = (HERE / "chapters" / name).read_text(encoding="utf-8")
    kept = []

    def keep(fragment):
        kept.append(fragment)
        return f"\n\nKEEP{len(kept) - 1}KEEP\n\n"

    text = re.sub(r"^```(\w+)\n(.*?)^```$", lambda m: keep(code_block(m[2], m[1])), text, flags=re.S | re.M)
    text = re.sub(r"^!FIG:(\w+)$", lambda m: keep(FIGURES[m[1]]()), text, flags=re.M)
    text = re.sub(r"^:::(\w+)\n(.*?)^:::$",
                  lambda m: f'<div class="box {m[1]}" markdown="1">\n\n{m[2]}\n</div>', text, flags=re.S | re.M)
    out = markdown.markdown(text, extensions=["tables", "md_in_html", "sane_lists"])
    out = re.sub(r"\[\[(\w+)\]\]", lambda m: f'<span class="badge {BADGES[m[1]]}">{m[1]}</span>', out)
    out = re.sub(r"<p>KEEP(\d+)KEEP</p>", lambda m: kept[int(m[1])], out)
    out = re.sub(r"<h1>(Part [A-Z] .*?)</h1>", r'<h1 class="part">\1</h1>', out)
    return out


def number_headings(page):
    """Gives every numbered heading an id (s36, s36-1) and collects the contents list."""
    toc = []

    def add(m):
        level, attrs, title = m[1], m[2], m[3]
        plain = re.sub(r"<span class=\"badge.*?</span>|<[^>]+>", "", title).strip()
        number = re.match(r"(\d+[a-z]?(?:\.\d+[a-z]?)?)\.?\s", plain)
        if 'class="part"' in attrs:
            ident, kind = "p" + str(len(toc)), "part"
        elif number:
            ident, kind = "s" + number[1].replace(".", "-"), "sub" if "." in number[1] else "chapter"
        elif level == "1" and "first" not in attrs:
            ident, kind = "x" + str(len(toc)), "chapter"
        else:
            return m[0]
        toc.append((kind, ident, plain))
        return f'<h{level}{attrs} id="{ident}">{title}</h{level}>'

    page = re.sub(r"<h([123])([^>]*)>(.*?)</h\1>", add, page, flags=re.S)
    known = {ident for _, ident, _ in toc}

    def link(m):
        ident = "s" + m[1].replace(".", "-")
        if ident not in known:
            raise SystemExit(f"Section {m[1]} is referenced but does not exist")
        return f'<a href="#{ident}">§{m[1]}</a>'

    page = re.sub(r"§(\d+[a-z]?(?:\.\d+[a-z]?)?)", link, page)
    return page, toc


def contents(toc, pages):
    """The contents list. pages maps heading id -> page number (empty on the first pass)."""
    rows = []
    for kind, ident, title in toc:
        if kind == "sub":
            continue
        rows.append(f'<a class="{kind}" href="#{ident}"><span>{title}</span><i></i><b>{pages.get(ident, "00")}</b></a>')
    return '<div class="contents">' + "".join(rows) + "</div>"
