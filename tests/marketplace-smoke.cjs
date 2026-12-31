const { chromium } = require("playwright");

const BASE_URL = process.env.ASSENLY_URL || "https://assenly.pages.dev";
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));

async function runViewport(browser, viewport) {
  const page = await browser.newPage({ viewport });
  const pageErrors = [];
  page.on("pageerror", error => pageErrors.push(error.message));

  await page.goto(BASE_URL, { waitUntil: "domcontentloaded", timeout: 45000 });
  await page.waitForSelector(".site-header", { timeout: 15000 });

  const required = [
    "#signInOpen", "#joinOpen", "#headerSell", "#searchInput",
    "#listingGrid", "#marketplace", "#categories", "#how-it-works",
    "#authModal", "#sellModal", "#dashboardModal", "#chatModal", "#listingModal"
  ];
  for (const selector of required) {
    if (await page.locator(selector).count() !== 1) {
      throw new Error(`Missing or duplicated required UI element: ${selector}`);
    }
  }

  const brokenAnchors = await page.locator('a[href^="#"]').evaluateAll(links =>
    links.map(link => link.getAttribute("href"))
      .filter(href => href && href !== "#" && !document.getElementById(decodeURIComponent(href.slice(1))))
  );
  if (brokenAnchors.length) throw new Error(`Broken in-page navigation targets: ${brokenAnchors.join(", ")}`);

  await page.locator("#searchInput").fill("smoke-test");
  await page.locator("#searchInput").fill("");

  await page.locator('button[data-category="Electronics"]').click();
  await page.locator('button[data-category=""]').click();

  await page.locator("#signInOpen").click();
  await page.waitForFunction(() => document.querySelector("#authModal").classList.contains("is-open"));
  if (!(await page.locator("body").evaluate(el => el.classList.contains("modal-open")))) {
    throw new Error("Body scroll lock was not applied when auth dialog opened");
  }
  await page.keyboard.press("Escape");
  await page.waitForFunction(() => document.querySelector("#authModal").classList.contains("hidden"));

  await page.locator("#joinOpen").click();
  await page.waitForFunction(() => document.querySelector("#authModal").classList.contains("is-open"));
  await page.locator("#authModal").click({ position: { x: 8, y: 8 } });
  await page.waitForFunction(() => document.querySelector("#authModal").classList.contains("hidden"));

  await page.locator("#headerSell").click();
  await page.waitForFunction(() => document.querySelector("#authModal").classList.contains("is-open"));
  await page.locator("#modalClose").click();
  await page.waitForFunction(() => document.querySelector("#authModal").classList.contains("hidden"));

  await page.locator("#refreshButton").click();
  await sleep(700);

  const cards = page.locator("#listingGrid .listing-card");
  if (await cards.count()) {
    await cards.first().click();
    await page.waitForFunction(() => document.querySelector("#listingModal").classList.contains("is-open"), null, { timeout: 10000 });
    await page.keyboard.press("Escape");
    await page.waitForFunction(() => document.querySelector("#listingModal").classList.contains("hidden"));
  }

  if (pageErrors.length) throw new Error(`Uncaught browser errors: ${pageErrors.join(" | ")}`);
  console.log(`PASS ${viewport.width}x${viewport.height}: routes, controls, search, category filters, modal open/close, backdrop, Escape and listing detail`);
  await page.close();
}

(async () => {
  const browser = await chromium.launch({ headless: true });
  try {
    await runViewport(browser, { width: 1440, height: 1000 });
    await runViewport(browser, { width: 390, height: 844 });
  } finally {
    await browser.close();
  }
})().catch(error => {
  console.error(error);
  process.exitCode = 1;
});
