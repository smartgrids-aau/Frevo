/*
 * Walks through the export of a controller in the workbench, in a real browser.
 *
 *   ./frevo run experiments/pole-balancing.frevo
 *   ./frevo ui --port 8765 --no-browser &
 *   node src/test/ui/export.js [experiment name] [screenshot.png]
 *
 * Needs Node.js with Playwright. Prints what it sees; exits with 1 if something is wrong.
 */
const { chromium } = require("playwright");

(async () => {
  const name = process.argv[2] || "pole-balancing", shot = process.argv[3];
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1280, height: 900 }, acceptDownloads: true });
  const problems = [];
  page.on("pageerror", e => problems.push(e.message));
  page.on("console", m => { if (m.type() === "error") problems.push(m.text()); });
  const check = (condition, what) => { console.log((condition ? "ok   " : "FAIL ") + what); if (!condition) problems.push(what); };

  await page.goto("http://127.0.0.1:8765/#/results/" + name);
  await page.waitForSelector('h2:has-text("How fast")');
  await page.locator("tr.clickable").first().click();
  await page.locator("details.deploy summary").click();
  await page.waitForSelector(".deploy-grid");

  // The exported JavaScript runs in the page and passes its self test.
  const selfTest = await page.locator(".tryit .status").innerText();
  check(selfTest.startsWith("Self test passed"), "self test of the exported JavaScript: " + selfTest.slice(0, 40));

  // Moving a sensor makes the controller decide again.
  const width = () => page.locator(".tryit .meter i").first().evaluate(e => e.style.width);
  const before = await width();
  const sliders = page.locator(".tryit input[type=range]");
  for (let i = 0; i < await sliders.count(); i++)
    await sliders.nth(i).evaluate(e => { e.value = e.max; e.dispatchEvent(new Event("input")); });
  const after = await width();
  check(before !== after, `an action follows the sensors (${before} -> ${after})`);
  check((await page.locator(".tryit .row .muted").innerText()).includes("decisions since"), "decisions are counted");
  await page.locator('.tryit button:has-text("Reset")').click();
  check((await page.locator(".tryit .row .muted").innerText()).startsWith("1 decision"), "reset starts over");

  // Every language can be chosen and shows its code.
  for (const [title, file] of [["Arduino", "controller.ino"], ["Python", "controller.py"], ["Java", "Controller.java"],
    ["C#", "Controller.cs"], ["JavaScript", "controller.js"], ["C", "controller.c"]]) {
    await page.locator(".code .pill").filter({ hasText: new RegExp("^" + title.replace("#", "\\#") + "$") }).click();
    await page.waitForFunction(t => document.querySelector(".code .pill.selected")?.textContent === t, title);
    const button = await page.locator(".code button.primary").innerText();
    const code = await page.locator(".code pre").innerText();
    check(button === "Download " + file && code.includes("exported from FREVO"), `${title}: ${file}, ${code.split("\n").length} lines`);
  }
  const [download] = await Promise.all([page.waitForEvent("download"), page.locator(".code button.primary").click()]);
  check(download.suggestedFilename() === "controller.c", "download of " + download.suggestedFilename());

  // Another candidate: the panel follows.
  await page.locator(".pill", { hasText: /^0$/ }).first().click().catch(() => {});
  await page.waitForSelector(".deploy-grid");

  if (shot) {
    await page.locator("details.deploy").scrollIntoViewIfNeeded();
    await page.locator("details.deploy").screenshot({ path: shot });
  }
  await browser.close();
  console.log(problems.length ? "PROBLEMS:\n" + problems.join("\n") : "all fine");
  process.exit(problems.length ? 1 : 0);
})();
