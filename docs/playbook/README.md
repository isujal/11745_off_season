# Software Playbook source

`docs/FRC_Software_Playbook.pdf` is built from the files in this folder. Never edit the PDF itself.

| File | What it holds |
|---|---|
| `make_playbook.py` | Cover, "The short answer", Parts A to E and the appendices (HTML), and the order of the chapters |
| `chapters/*.md` | "Find your task" and Parts F to O, in Markdown |
| `figures.py` | The drawn diagrams (SVG) |
| `markup.py` | Turns the Markdown into HTML, numbers headings, checks links |
| `playbook.css`, `render_playbook.js` | Page design and PDF export |
| `page_numbers.py`, `build.sh` | Page numbers for the contents list, and the full build |

## Update it

1. Edit the right chapter, or `make_playbook.py` for the older parts. Add a row to Appendix C (what exists in the code) and to the change log, both in `make_playbook.py`. If it answers a "how do I" question, also add it to `chapters/00-finder.md`.
2. Build:
   ```bash
   pip install markdown pygments pypdf
   docs/playbook/build.sh
   ```
   This also needs Node with the `playwright` package and its Chromium browser. The fonts Inter and JetBrains Mono are used if installed, otherwise the system fonts.
3. Look through the changed pages, commit the PDF and the sources together, and push to **main**.

## Extra Markdown in the chapters

| Write | Result |
|---|---|
| `[[2026]]`, `[[2027]]` | Season badge. Keep advice for the two seasons apart |
| `[[MEASURED]]`, `[[START]]` | Says where a number came from: measured on our robot, or only a first guess. Every tuning value needs one |
| `:::rule`, `:::good`, `:::warn`, `:::box`, closed with `:::` | Coloured box |
| `!FIG:frames` | A diagram from `figures.py` |
| `§48` | A link to that section. The build stops if the section does not exist |

Section numbers are written by hand in the headings (`## 48. ...`). Add new sections at the end of a part as `48.x` so that old references stay right.
