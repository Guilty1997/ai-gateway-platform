import { describe, expect, it } from 'vitest';
import { clearToken, getToken, setToken } from './auth';

describe('管理 Token 存储', () => {
  it('默认只放内存，刷新后不残留', () => {
    clearToken();
    setToken('secret-a');
    expect(getToken()).toBe('secret-a');
    clearToken();
    expect(getToken()).toBeNull();
    expect(sessionStorage.length).toBe(0);
  });

  it('选择仅本标签页记住时才写 sessionStorage', () => {
    clearToken();
    setToken('secret-b', true);
    expect(sessionStorage.getItem('aigw.admin.token')).toBe('secret-b');
    clearToken();
    expect(sessionStorage.getItem('aigw.admin.token')).toBeNull();
  });
});
