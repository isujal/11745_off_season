# Software Playbook source

`docs/FRC_Software_Playbook.pdf` is built from `make_playbook.py` (HTML) and `render_playbook.js` (Chromium/Playwright to PDF).

## Update it
1. Edit `make_playbook.py`: add the pattern to the right section, add a row to Appendix C (what exists in the code) and to the change log.
2. Build:
   ```bash
   python3 docs/playbook/make_playbook.py /tmp/playbook.html
   node docs/playbook/render_playbook.js /tmp/playbook.html "$PWD/docs/FRC_Software_Playbook.pdf"
   ```
   (needs Python 3 and Node with the `playwright` package and a Chromium browser)
3. Check a few pages, commit the PDF and the generator together, push to **main**.
