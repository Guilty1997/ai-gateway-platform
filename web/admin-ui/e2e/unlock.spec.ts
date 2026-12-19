import { expect, test } from '@playwright/test';

test('解锁页不接受错误 Token，且不写 localStorage', async ({ page }) => {
  await page.goto('/unlock');
  await expect(page.getByText('管理台解锁')).toBeVisible();

  await page.getByPlaceholder('粘贴 GATEWAY_ADMIN_TOKEN').fill('bad-token');
  await page.getByRole('button', { name: '解锁管理台' }).click();

  await expect(page.getByRole('alert')).toBeVisible({ timeout: 10_000 });
  expect(await page.evaluate(() => localStorage.length)).toBe(0);
});
