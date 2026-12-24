import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError, api, fetchSession, login, setUnauthorizedHandler } from './client';
import { getCsrfToken, getIdentity, setIdentity } from '../app/auth';

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('管理端 API 客户端', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    setIdentity(null);
    setUnauthorizedHandler(() => undefined);
  });

  it('登录成功写入身份与 CSRF token，凭据不带 Bearer 且不使用 localStorage', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(jsonResponse(200, { userId: 1, username: 'admin', role: 'ADMIN', csrfToken: 'csrf-1' }));
    vi.stubGlobal('fetch', fetchMock);

    const identity = await login('admin', 'InitPass123456');

    expect(identity).toEqual({ userId: 1, username: 'admin', role: 'ADMIN', csrfToken: 'csrf-1' });
    expect(getIdentity()).toEqual(identity);
    expect(getCsrfToken()).toBe('csrf-1');
    expect(localStorage.length).toBe(0);
    expect(sessionStorage.length).toBe(0);

    const init = fetchMock.mock.calls[0]?.[1] as RequestInit;
    expect(init.credentials).toBe('same-origin');
    const headers = init.headers as Record<string, string>;
    expect(headers.Authorization).toBeUndefined();
    expect(headers['X-CSRF-Token']).toBeUndefined();
  });

  it('写请求自动带 X-CSRF-Token，GET 请求不带', async () => {
    setIdentity({ userId: 1, username: 'admin', role: 'ADMIN', csrfToken: 'csrf-1' });
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(200, { ok: true }));
    vi.stubGlobal('fetch', fetchMock);

    await api.post('/admin/apps', { name: 'demo' });
    await api.get('/admin/apps');

    const postInit = fetchMock.mock.calls[0]?.[1] as RequestInit;
    expect((postInit.headers as Record<string, string>)['X-CSRF-Token']).toBe('csrf-1');
    const getInit = fetchMock.mock.calls[1]?.[1] as RequestInit;
    expect((getInit.headers as Record<string, string>)['X-CSRF-Token']).toBeUndefined();
  });

  it('业务请求 401 时清空登录态并触发跳登录', async () => {
    setIdentity({ userId: 1, username: 'admin', role: 'ADMIN', csrfToken: 'csrf-1' });
    const unauthorized = vi.fn();
    setUnauthorizedHandler(unauthorized);
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        jsonResponse(401, {
          code: '40111',
          message: '未登录或会话已失效',
        }),
      ),
    );

    await expect(api.get('/admin/apps')).rejects.toMatchObject({ code: '40111', status: 401 });

    expect(getIdentity()).toBeNull();
    expect(unauthorized).toHaveBeenCalledTimes(1);
  });

  it('登录失败 401 不触发全局跳登录，并抛出统一错误信息', async () => {
    const unauthorized = vi.fn();
    setUnauthorizedHandler(unauthorized);
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        jsonResponse(401, {
          code: '40112',
          message: '用户名或密码错误',
        }),
      ),
    );

    const error = await login('admin', 'wrong').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).code).toBe('40112');
    expect((error as ApiError).message).toBe('用户名或密码错误');
    expect(unauthorized).not.toHaveBeenCalled();
    expect(getIdentity()).toBeNull();
  });

  it('fetchSession 未登录返回 null 且不触发跳登录', async () => {
    const unauthorized = vi.fn();
    setUnauthorizedHandler(unauthorized);
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        jsonResponse(401, {
          code: '40111',
          message: '未登录或会话已失效',
        }),
      ),
    );

    await expect(fetchSession()).resolves.toBeNull();
    expect(unauthorized).not.toHaveBeenCalled();
  });
});
