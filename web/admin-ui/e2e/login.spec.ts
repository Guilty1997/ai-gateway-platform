import { expect, test } from '@playwright/test';

test('登录页拒绝错误密码且不写 localStorage', async ({ page }) => {
  await page.goto('/login');
  await expect(page.getByText('管理台登录')).toBeVisible();

  await page.getByPlaceholder('管理员用户名').fill('admin');
  await page.getByPlaceholder('密码').fill('wrong-password');
  await page.getByRole('button', { name: /登\s*录/ }).click();

  await expect(page.getByRole('alert')).toBeVisible({ timeout: 10_000 });
  expect(await page.evaluate(() => localStorage.length)).toBe(0);
});
