import { describe, expect, it } from 'vitest';
import { getCsrfToken, getIdentity, setIdentity } from './auth';

describe('管理端登录态', () => {
  it('初始为空，设置后可读取身份与 CSRF token', () => {
    setIdentity(null);
    expect(getIdentity()).toBeNull();
    expect(getCsrfToken()).toBeNull();

    setIdentity({ userId: 1, username: 'admin', role: 'ADMIN', csrfToken: 'csrf-abc' });
    expect(getIdentity()?.username).toBe('admin');
    expect(getCsrfToken()).toBe('csrf-abc');

    setIdentity(null);
    expect(getIdentity()).toBeNull();
    expect(getCsrfToken()).toBeNull();
  });
});
