const { chromium } = require('playwright');
(async () => {
  const b = await chromium.launch();
  const p = await b.newPage();
  await p.goto('file://' + process.argv[2]);
  await p.evaluate(() => document.fonts.ready);
  await p.pdf({ path: process.argv[3], format: 'A4', printBackground: true, preferCSSPageSize: true,
    outline: true, tagged: true, displayHeaderFooter: true,
    headerTemplate: '<div></div>',
    footerTemplate: '<div style="font-family:Inter,sans-serif;font-size:7.5px;width:100%;padding:0 15mm;display:flex;justify-content:space-between;color:#5f6c7b"><span>Team 11745 FRC Programming Playbook</span><span class="pageNumber"></span></div>' });
  await b.close();
})();
