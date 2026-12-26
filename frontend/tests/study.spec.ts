import { test, expect, Page } from "@playwright/test";
import { nextReview, reviewQueue } from "../app/review-schedule";
import type { Row } from "../app/library";

test.setTimeout(90000);
const click = (page: Page, name: string) =>
  page.getByRole("button", { name, exact: true }).first().click();
const select = (page: Page, name: string, value: string) =>
  page.getByLabel(name, { exact: true }).selectOption(value);

test("Scheduled reviews prioritize old misses and exclude copies or close decisions", () => {
  const now = new Date(2025, 1, 10, 14, 37).getTime();
  const original = {
    id: 1,
    time: now,
    loss: 1,
    replay: false,
    context: { uncertain: false },
    accepted: false,
  } as Row;
  const rows = [
    original,
    { ...original, id: 2, context: { ...original.context, uncertain: true } },
    { ...original, id: 3, replay: true },
    { ...original, id: 4, accepted: true },
    { ...original, id: 5, time: now - 1 },
  ];
  expect(reviewQueue(rows, now).ids).toEqual([5, 1]);
  original.review = nextReview(original, true, now);
  expect(reviewQueue(rows, now).ids).toEqual([5]);
  const later = original.review.due;
  expect(later - now).toBe(86400000);
  original.review = nextReview(original, true, later);
  expect(original.review.due - later).toBe(3 * 86400000);
  const miss = nextReview(original, false, later);
  expect(miss).toEqual({ streak: 0, due: later + 600000 });
});

test("Button and blind chart, legal shortcuts, spaced retry and leaving a short stack", async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/");
  await click(page, "Range chart");
  await click(page, "Shove or fold");
  await select(page, "Chart depth", "6");
  await click(page, "Update range");
  await expect(page.locator(".rangeinfo")).toContainText("Best-response gap", {
    timeout: 20000,
  });
  await click(page, "AA");
  await click(page, "Practice AA");
  await expect(page.locator(".call")).toHaveCount(0);
  await expect(page.locator(".size")).toHaveCount(0);
  await page.keyboard.press("c");
  await expect(page.locator(".moves .primary")).toContainText("All-in 6 BB");
  await click(page, "Fold");
  await expect(page.locator(".feedback")).toContainText("Folded too soon");
  await expect(page.locator(".compare")).toHaveCount(0);
  await click(page, "Review");
  await click(page, "Review 1 now");
  await expect(page.locator(".moves .primary")).toBeVisible();
  await page.reload();
  await expect(page.locator(".moves .primary")).toBeVisible();
  await page.keyboard.press("r");
  await click(page, "Review results");
  await expect(page.getByText(/Next retry due/)).toBeVisible();
  await expect(page.locator(".entry")).toHaveCount(2);
  await page.getByText("Detailed stats & practice plan").click();
  await expect(page.locator(".learning")).toContainText("0 original decisions");
  await click(page, "Practice");
  await click(page, "Setup");
  await select(page, "Position", "BB");
  await select(page, "Starting stack", "4");
  await click(page, "Deal drill");
  await expect(page.locator(".moves .primary")).toHaveCount(0);
  await expect(page.locator(".moves .call")).toContainText("Call 3 BB");
  await page.keyboard.press("r");
  await page.keyboard.press("c");
  await expect(page.locator(".feedback")).toBeVisible();
  await click(page, "Full hand");
  await expect(page.locator(".size")).toBeVisible();
  await expect(page.locator(".toast")).toHaveCount(0);
});

test("Four-color deck persists and comparing assumptions never replaces the original grade", async ({
  page,
}) => {
  await page.goto("/");
  await click(page, "Setup");
  await select(page, "Players", "2");
  await select(page, "Your position", "BB");
  await select(page, "Street", "River");
  await select(page, "Action", "Facing bet");
  await page.getByLabel("Four-color deck").check();
  await click(page, "Deal drill");
  await expect(page.locator(".stage .board .card")).toHaveCount(5);
  await page.reload();
  await expect(page.locator("html")).toHaveAttribute("data-deck", "four");
  await page.locator(".call").click();
  await expect(page.locator(".feedback")).toBeVisible({ timeout: 20000 });
  const original = await page.locator(".feedback").textContent();
  await page.getByText("Compare opponents", { exact: true }).click();
  for (const profile of ["Nit", "Calling station", "GTO"]) {
    await select(page, "Comparison style", profile);
    await click(page, "Compare");
    await expect(page.locator(".compared")).toBeVisible({ timeout: 20000 });
    await expect(page.locator(".compared")).toContainText(
      profile === "GTO" ? "Baseline" : profile,
    );
    expect(await page.locator(".feedback").textContent()).toBe(original);
  }
  await click(page, "Review");
  await expect(page.locator(".entry")).toHaveCount(1);
  await page.getByText("Detailed stats & practice plan").click();
  await expect(page.locator(".learning")).toContainText("1 original decision");
});

test("Delayed coaching plays on, survives a refresh, then opens the whole hand", async ({
  page,
}) => {
  await page.goto("/");
  await click(page, "Setup");
  await page
    .getByRole("dialog")
    .getByRole("button", { name: "Full hand", exact: true })
    .click();
  await select(page, "Players", "2");
  await select(page, "Your position", "BTN");
  await select(page, "Opponent style", "Calling station");
  await select(page, "Coaching", "end");
  await click(page, "Deal hand");
  let moves = 0;
  for (let i = 0; i < 14; i++) {
    await expect(page.locator(".moves .call")).toBeVisible();
    const result = page.waitForResponse((r) => r.url().endsWith("/api/act"));
    await page.locator(".moves .call").click();
    moves++;
    const body = await (await result).json();
    await expect(page.locator(".working")).toHaveCount(0, { timeout: 20000 });
    if (body.hand.done) break;
    await expect(page.locator(".feedback")).toHaveCount(0);
    if (moves === 1) {
      await page.reload();
      await expect(page.locator(".moves .call")).toBeVisible();
      await expect(page.locator(".feedback")).toHaveCount(0);
    }
  }
  expect(moves).toBeGreaterThan(1);
  await expect(page.locator(".feedback")).toBeVisible();
  await page.getByRole("button", { name: /Review all/ }).click();
  await expect(page.locator(".timeline button")).toHaveCount(moves);
  await expect(page.locator(".timeline button").first()).toHaveAttribute(
    "aria-pressed",
    "true",
  );
  await page.locator(".timeline button").last().click();
  await expect(page.locator(".timeline button").last()).toHaveAttribute(
    "aria-pressed",
    "true",
  );
  await click(page, "Close");
  await click(page, "Next hand");
  await expect(page.locator(".moves")).toBeVisible();
});

test("Equity check rejects blockers and lists every available turn", async ({
  page,
}) => {
  await page.setViewportSize({ width: 375, height: 810 });
  await page.goto("/");
  await click(page, "Setup");
  await select(page, "Players", "2");
  await select(page, "Your position", "BTN");
  await select(page, "Street", "Flop");
  await select(page, "Action", "Facing bet");
  await page.locator("summary").filter({ hasText: "Choose cards" }).click();
  await page.setViewportSize({ width: 1150, height: 900 });
  for (const card of ["As", "Ks", "Qs", "Js", "Ts"]) await click(page, card);
  await click(page, "Deal drill");
  await page.locator(".call").click();
  await page.setViewportSize({ width: 375, height: 810 });
  await page.getByText("Compare opponents", { exact: true }).click();
  await click(page, "Exact hand");
  await page.getByLabel("Opponent cards").fill("As Ad");
  await click(page, "Check equity");
  await expect(page.locator(".compare [role=alert]")).toBeVisible();
  await page.getByLabel("Opponent cards").fill("Ac Ad");
  await click(page, "Check equity");
  await expect(page.locator(".matchresult")).toContainText("100%");
  await expect(page.locator(".matchresult")).toContainText(
    "990 possible boards",
  );
  await page.getByText("Equity by turn").click();
  await expect(page.locator(".nextcards > div")).toHaveCount(45);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
});
