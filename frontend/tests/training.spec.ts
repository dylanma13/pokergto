import { test, expect, Page } from "@playwright/test";
test.setTimeout(90000);
const press = (page: Page, name: string) =>
  page.getByRole("button", { name, exact: true }).first().click();
async function visit(page: Page) {
  await page.goto("/");
  await expect(page).toHaveTitle(/NoLimit/);
  await expect(page.locator(".brand").first()).toHaveText("NoLimit");
  await expect(page.getByText("Sign in", { exact: true })).toHaveCount(0);
  await expect(page.locator(".moves")).toBeVisible();
  await expect(page.locator("nav button")).toHaveCount(2);
}
const select = (page: Page, label: string, value: string) =>
  page.getByLabel(label, { exact: true }).selectOption(value);
test("Phone setup, bookmark and local note, saved retry and refresh persistence", async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await visit(page);
  await press(page, "Setup");
  await select(page, "Players", "9");
  await select(page, "Action", "Facing bet");
  await select(page, "Street", "River");
  await page.locator("summary").filter({ hasText: "Choose cards" }).click();
  await press(page, "As");
  await press(page, "Ks");
  await expect(
    page.getByRole("button", { name: "As", exact: true }),
  ).toBeDisabled();
  for (const c of ["Qs", "Js", "Ts", "7s", "5s"]) await press(page, c);
  await page.locator("summary").filter({ hasText: "Save this setup" }).click();
  await page.getByLabel("Setup name").fill("Royal river");
  await press(page, "Save");
  await expect(page.getByText("Setup saved.")).toBeVisible();
  await press(page, "Deal drill");
  await expect(page.locator(".seat")).toHaveCount(9);
  await page.locator(".call").click();
  await expect(page.locator(".feedback")).toBeVisible({ timeout: 20000 });
  await press(page, "Save");
  await expect(
    page.getByRole("button", { name: "Saved", exact: true }),
  ).toBeVisible();
  await press(page, "Add note");
  const requests: string[] = [];
  page.on("request", (request) => requests.push(request.postData() || ""));
  await page.getByLabel("Decision note").fill("Study this blocker");
  await press(page, "Save note");
  await expect(page.locator("textarea")).toHaveCount(0);
  await page.reload();
  await expect(page.locator(".feedback")).toBeVisible();
  await press(page, "Review");
  await press(page, "Saved");
  await expect(page.locator(".entry")).toHaveCount(1);
  await press(page, "Filters");
  await page.getByLabel("Search hands or notes").fill("blocker");
  await page.locator(".entry").first().click();
  await press(page, "Notes");
  await expect(page.getByLabel("Decision note")).toHaveValue(
    "Study this blocker",
  );
  await press(page, "Close");
  await press(page, "Practice 1 saved decision");
  await press(page, "Fold");
  await expect(
    page.getByRole("button", { name: "Review results" }),
  ).toBeVisible({ timeout: 15000 });
  await press(page, "Review results");
  await page.reload();
  await press(page, "Setup");
  await page.getByText(/My setups/).click();
  await press(page, "Royal river");
  await expect(page.getByText("Loaded Royal river")).toBeVisible();
  await press(page, "Close");
  await press(page, "Review");
  await expect(page.locator(".entry")).toHaveCount(2);
  expect(requests.join(" ")).not.toContain("Study this blocker");
  await page.getByText("Detailed stats & practice plan").click();
  await expect(page.locator(".learning")).toContainText("1 original decision");
});
test("Chart, suggested drills and persistent results", async ({ page }) => {
  await visit(page);
  await press(page, "Setup");
  await select(page, "Your position", "CO");
  await press(page, "Deal drill");
  await press(page, "Range chart");
  await expect(page.locator(".matrix button")).toHaveCount(169);
  await expect(page.locator(".rangeinfo .frequency").first()).toBeVisible({
    timeout: 30000,
  });
  await press(page, "AA");
  await press(page, "Practice AA");
  await press(page, "Fold");
  await expect(page.locator(".feedback")).toBeVisible({ timeout: 15000 });
  await press(page, "Review");
  await press(page, "Train 5 spots");
  for (let i = 0; i < 5; i++) {
    await page.locator(".call").click();
    await expect(page.locator(".feedback")).toBeVisible({ timeout: 15000 });
    await press(page, i === 4 ? "Review results" : "Next drill");
  }
  await expect(page.locator(".entry")).toHaveCount(6);
  await page.getByText("Detailed stats & practice plan").click();
  await expect(page.locator(".trendchart")).toBeVisible();
  const interval = page.getByRole("slider", { name: "Decision interval" });
  await interval.press("Home");
  await expect(interval).toHaveValue("1");
  await interval.press("ArrowRight");
  await expect(interval).toHaveAttribute(
    "aria-valuetext",
    /2 of 6, .*Accuracy/,
  );
  await press(page, "EV loss");
  await expect(interval).toHaveAttribute(
    "aria-valuetext",
    /Mean EV loss .* BB/,
  );
  await page.setViewportSize({ width: 360, height: 800 });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
});
test("Custom pot, opponent all-in, exact evaluation and bet sizing", async ({
  page,
}) => {
  await visit(page);
  await press(page, "Setup");
  await select(page, "Players", "2");
  await select(page, "Your position", "BTN");
  await select(page, "Street", "Flop");
  await select(page, "Action", "Facing bet");
  await page
    .locator("summary")
    .filter({ hasText: "Individual opponents" })
    .click();
  await select(page, "BB stack", "10");
  await select(page, "BB style", "Nit");
  await page.locator("summary").filter({ hasText: "Pot and bet size" }).click();
  await page.getByLabel("Set amounts in big blinds").check();
  await page.getByLabel("Pot before the bet").fill("8");
  await page.getByLabel("Bet to call").fill("6");
  await press(page, "Deal drill");
  await expect(page.locator(".pot")).toContainText("14 BB");
  await expect(page.locator(".size")).toHaveCount(0);
  await press(page, "Call 6 BB");
  await page.getByText("Action frequencies & EV").click();
  await expect(page.locator(".feedback")).toContainText("All-in enumeration");
  await press(page, "Setup");
  await press(page, "Reset");
  await select(page, "Players", "2");
  await select(page, "Street", "River");
  await select(page, "Action", "Facing bet");
  await press(page, "Deal drill");
  await page.getByLabel("Bet size in big blinds").fill("20.3");
  await press(page, "Raise to 20.3 BB");
  await press(page, "Run deeper analysis");
  await expect(page.getByText(/Deeper estimate/)).toBeVisible({
    timeout: 20000,
  });
  await press(page, "Show original grade");
  await press(page, "Review");
  await expect(page.locator(".entry")).toHaveCount(2);
});
test("Play a complete hand, continue between streets and replay", async ({
  page,
}) => {
  await visit(page);
  await press(page, "Setup");
  await page
    .getByRole("dialog")
    .getByRole("button", { name: "Full hand" })
    .click();
  await select(page, "Players", "2");
  await select(page, "Your position", "BTN");
  await select(page, "Opponent style", "Calling station");
  await press(page, "Deal hand");
  await expect(page.locator(".street")).toHaveText("Preflop");
  for (let i = 0; i < 12; i++) {
    await page.locator(".call").click();
    await expect(page.locator(".feedback")).toBeVisible({ timeout: 20000 });
    if (await page.getByRole("button", { name: "Next hand" }).count()) break;
    await press(page, "Continue hand");
  }
  await expect(page.locator(".outcome")).toBeVisible();
  await press(page, "Review");
  await page.locator(".entry").first().click();
  await press(page, "Replay spot");
  await expect(page.locator(".moves")).toBeVisible();
});
test("Shuffle cycles persist through refresh and pinned settings can be released", async ({
  page,
}) => {
  await visit(page);
  const positions = new Set<string>(),
    streets = new Set<string>();
  for (let i = 0; i < 6; i++) {
    positions.add(await page.locator(".you .position").innerText());
    if (i < 4) streets.add(await page.locator(".street").innerText());
    if (i === 2) {
      await page.reload();
      await expect(page.locator(".moves")).toBeVisible();
    }
    if (i !== 5) {
      const before = await page.locator(".you .position").innerText();
      await press(page, "Random spot");
      await expect(page.locator(".you .position")).not.toHaveText(before);
    }
  }
  expect(positions.size).toBe(6);
  expect(streets.size).toBe(4);
  await press(page, "Setup");
  await select(page, "Your position", "SB");
  await select(page, "Deal style", "natural");
  await select(page, "Street", "Flop");
  await page.getByLabel("Keep all 6 players in postflop").check();
  await press(page, "Deal drill");
  await expect(page.locator(".you .position")).toHaveText("SB");
  await expect(page.locator(".folded")).toHaveCount(0);
  await page.locator(".call").click();
  await press(page, "Next drill");
  await expect(page.locator(".you .position")).toHaveText("SB");
  await press(page, "Random spot");
  await press(page, "Setup");
  await expect(page.getByLabel("Your position")).toHaveValue("Random");
  await expect(page.getByLabel("Street", { exact: true })).toHaveValue(
    "Random",
  );
});
test("Local history, duplicate-tab guard, CSV and isolated browsers", async ({
  page,
  browser,
}) => {
  await visit(page);
  const other = await page.context().newPage();
  await visit(other);
  await page.locator(".call").click();
  await expect(page.locator(".feedback")).toBeVisible({ timeout: 20000 });
  await other.locator(".call").click();
  await expect(other.locator(".toast")).toContainText("Another tab");
  await other.reload();
  await expect(other.locator(".feedback")).toBeVisible();
  await other.close();
  await press(page, "Review");
  await expect(page.locator(".entry")).toHaveCount(1);
  const download = page.waitForEvent("download");
  await press(page, "Export decisions as CSV");
  expect((await download).suggestedFilename()).toBe("NoLimit-decisions.csv");
  const guest = await browser.newPage();
  await visit(guest);
  await press(guest, "Review");
  await expect(guest.getByText("Start with one decision")).toBeVisible();
  await guest.close();
  await press(page, "Browser data");
  page.once("dialog", (d) => d.accept());
  await press(page, "Clear practice data");
  await expect(page.locator(".moves")).toBeVisible();
  await press(page, "Review");
  await expect(page.getByText("Start with one decision")).toBeVisible();
});
test("A pair with an open-ender on mobile and the heads-up turn evaluation", async ({
  page,
}) => {
  await visit(page);
  await press(page, "Setup");
  await select(page, "Street", "Turn");
  await select(page, "Action", "Facing bet");
  await select(page, "Players", "2");
  await select(page, "Your position", "BTN");
  await page.locator("summary").filter({ hasText: "Choose cards" }).click();
  for (const c of ["2c", "Jd", "2h", "9c", "Ts", "Qh"]) await press(page, c);
  await press(page, "Deal drill");
  await page.setViewportSize({ width: 360, height: 800 });
  await expect(page.locator(".mycards")).toContainText("Bottom pair");
  await expect(page.locator(".drawlabel")).toHaveText(
    "Open-ended straight draw",
  );
  await expect(page.locator(".drawdetail")).toHaveText("8 or K · 8 cards");
  await page.locator(".call").click();
  await expect(page.locator(".feedback")).toContainText("8 of the 46", {
    timeout: 15000,
  });
  await page.getByText("Action frequencies & EV").click();
  await press(page, "Solver details");
  await expect(page.locator(".explain")).toContainText("45,540");
  await expect(page.locator(".feedback .actionev")).toHaveCount(2);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
});

test("Import PokerStars decisions, skip duplicates, inspect solver checkpoints and replay", async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await visit(page);
  const prior = (await page.locator(".you .pocket").textContent())!;
  await press(page, "Review");
  await press(page, "Import hands");
  const file = page.getByLabel("Hand history file");
  await file.setInputFiles({
    name: "bad.txt",
    mimeType: "text/plain",
    buffer: Buffer.from("unsupported"),
  });
  await expect(page.getByRole("dialog").getByRole("alert")).toContainText(
    "No PokerStars",
  );
  await file.setInputFiles("public/NoLimit-example.txt");
  await press(page, "Analyze 2 hands");
  await expect(page.getByRole("status")).toContainText(
    "2 imported · 5 decisions",
    { timeout: 30000 },
  );
  await press(page, "Back to Review");
  await expect(page.locator(".entry")).toHaveCount(5);
  await press(page, "Practice");
  await expect(page.locator(".you .pocket")).toHaveText(prior);
  await page.reload();
  await press(page, "Review");
  await press(page, "Import hands");
  await file.setInputFiles("public/NoLimit-example.txt");
  await press(page, "Analyze 2 hands");
  await expect(page.getByRole("status")).toContainText("2 duplicates");
  await press(page, "Back to Review");
  await press(page, "Filters");
  await select(page, "All sources", "Practice");
  await expect(page.locator(".entry")).toHaveCount(0);
  await select(page, "All sources", "Imported");
  await expect(page.locator(".entry")).toHaveCount(5);
  await page.locator(".entry").filter({ hasText: "River" }).click();
  await expect(page.locator(".timeline button")).toHaveCount(4);
  await page
    .locator("summary")
    .filter({ hasText: "Action frequencies" })
    .click();
  await press(page, "Solver details");
  await expect(page.locator(".tracebar")).toHaveCount(4);
  await expect(page.locator(".selectedgap").first()).toBeVisible();
  await expect(page.locator("dialog")).toHaveJSProperty("open", true);
  expect(
    await page.locator("dialog").evaluate((d) => d.scrollWidth - d.clientWidth),
  ).toBeLessThanOrEqual(1);
  await press(page, "Replay spot");
  await expect(page.locator(".moves")).toBeVisible();
  await page.locator(".call").click();
  await expect(page.locator(".feedback")).toBeVisible({ timeout: 20000 });
});
