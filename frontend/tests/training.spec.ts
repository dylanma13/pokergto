import { test, expect } from "@playwright/test";
test("Sign up, drill on a phone, replay and view desktop history", async ({
  page,
}) => {
  const click = (name: string) =>
    page.getByRole("button", { name, exact: true }).click();
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/");
  await expect(page).toHaveTitle(/NoLimit/);
  await expect(page.locator(".brand").first()).toHaveText("NoLimit");
  await expect(page.getByText("New to NoLimit?")).toBeVisible();
  await click("Create account");
  await page.getByLabel("Username").fill("test_player");
  await page.getByLabel("Password").fill("test-passphrase");
  await click("Create account");
  await page.getByRole("button", { name: /Single decision/ }).click();
  await page.getByLabel("Players", { exact: true }).selectOption("9");
  await page.getByLabel("Street", { exact: true }).selectOption("River");
  await page.getByLabel("Action", { exact: true }).selectOption("Facing bet");
  await page.getByPlaceholder("As Kh").fill("As Ah");
  await click("Deal decision");
  await expect(page.locator(".seat")).toHaveCount(9);
  await page.locator(".call").click();
  await expect(page.locator(".feedback")).toBeVisible();
  await click("Ranges");
  await expect(page.locator(".matrix button")).toHaveCount(169);
  await page.setViewportSize({ width: 1366, height: 850 });
  await click("History");
  await page.locator(".entry").click();
  await click("Replay spot");
  await click("Fold");
  await expect(page.locator(".feedback")).toBeVisible();
  await click("Sign out");
  await page.getByLabel("Username").fill("test_player");
  await page.getByLabel("Password").fill("test-passphrase");
  await click("Sign in");
  await click("History");
  await expect(page.locator(".entry")).toHaveCount(2);
});
