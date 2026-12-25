"""Reads which page each heading landed on, so the contents list can show it.

usage: page_numbers.py in.pdf out.json
"""
import json
import sys

from pypdf import PdfReader

reader = PdfReader(sys.argv[1])
pages = {name.lstrip("/"): reader.get_destination_page_number(dest) + 1
         for name, dest in reader.named_destinations.items()}
with open(sys.argv[2], "w", encoding="utf-8") as f:
    json.dump(pages, f)
print(f"{len(reader.pages)} pages, {len(pages)} link targets")
