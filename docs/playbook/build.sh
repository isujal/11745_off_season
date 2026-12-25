#!/usr/bin/env bash
# Builds docs/FRC_Software_Playbook.pdf. Two passes: the first finds the page numbers for the contents list.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
python3 "$here/make_playbook.py" "$tmp/book.html"
node "$here/render_playbook.js" "$tmp/book.html" "$tmp/first.pdf"
python3 "$here/page_numbers.py" "$tmp/first.pdf" "$tmp/pages.json"
python3 "$here/make_playbook.py" "$tmp/book.html" "$tmp/pages.json"
node "$here/render_playbook.js" "$tmp/book.html" "$here/../FRC_Software_Playbook.pdf"
python3 "$here/page_numbers.py" "$here/../FRC_Software_Playbook.pdf" "$tmp/check.json"
cmp "$tmp/pages.json" "$tmp/check.json" && echo "contents page numbers are correct"
