import { getCsrfToken, setIdentity, type AdminIdentity } from '../app/auth';
import type { ApiErrorBody, PageQuery } from './types';

export class ApiError extends Error {
  readonly code: string;
  readonly requestId?: string | null;
  readonly status: number;

  constructor(body: ApiErrorBody, status: number) {
    super(body.message || `请求失败（${status}）`);
    this.name = 'ApiError';
    this.code = body.code || String(status);
    this.requestId = body.requestId ?? null;
    this.status = status;
  }
}

/** 401 时跳转登录页的回调，由 App 注入，避免 api 层直接耦合 router。 */
let onUnauthorized: (() => void) | null = null;
export function setUnauthorizedHandler(handler: () => void): void {
  onUnauthorized = handler;
}

function buildUrl(path: string, query?: PageQuery): string {
  if (!query) return path;
  const params = new URLSearchParams();
  Object.entries(query).forEach(([key, value]) => {
    if (value === undefined || value === null || value === '') return;
    if (Array.isArray(value)) {
      value.forEach((item) => params.append(key, String(item)));
    } else {
      params.set(key, String(value));
    }
  });
  const search = params.toString();
  return search ? `${path}?${search}` : path;
}

const WRITE_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

interface RequestOptions {
  /** 认证相关接口（login/logout/session）发生 401 时不触发全局跳登录。 */
  authEndpoint?: boolean;
}

async function request<T>(path: string, query: PageQuery | undefined, init: RequestInit,
                          options: RequestOptions = {}): Promise<T> {
  const method = (init.method ?? 'GET').toUpperCase();
  const headers: Record<string, string> = {
    Accept: 'application/json',
    'Content-Type': 'application/json',
    ...(init.headers as Record<string, string> | undefined),
  };
  if (WRITE_METHODS.has(method)) {
    const csrf = getCsrfToken();
    if (csrf) headers['X-CSRF-Token'] = csrf;
  }

  let response: Response;
  try {
    response = await fetch(buildUrl(path, query), {
      ...init,
      headers,
      credentials: 'same-origin',
    });
  } catch {
    throw new ApiError({ code: 'NETWORK', message: '网络异常或管理台不可达' }, 0);
  }

  const body = (await response.json().catch(() => null)) as (T & Partial<ApiErrorBody>) | null;
  if (response.status === 401) {
    if (!options.authEndpoint) {
      setIdentity(null);
      onUnauthorized?.();
    }
    throw new ApiError(
      { code: body?.code ?? '40111', message: body?.message ?? '未登录或会话已失效', requestId: body?.requestId },
      401,
    );
  }
  if (!response.ok) {
    throw new ApiError(
      {
        code: body?.code ?? String(response.status),
        message: body?.message ?? response.statusText,
        requestId: body?.requestId,
      },
      response.status,
    );
  }
  return body as T;
}

const bare = {
  get: <T>(path: string, query?: PageQuery, options?: RequestOptions) =>
    request<T>(path, query, { method: 'GET' }, options),
  post: <T>(path: string, data?: unknown, query?: PageQuery, options?: RequestOptions) =>
    request<T>(path, query, { method: 'POST', body: data === undefined ? undefined : JSON.stringify(data) }, options),
  patch: <T>(path: string, data: unknown, query?: PageQuery, options?: RequestOptions) =>
    request<T>(path, query, { method: 'PATCH', body: JSON.stringify(data) }, options),
  put: <T>(path: string, data: unknown, query?: PageQuery, options?: RequestOptions) =>
    request<T>(path, query, { method: 'PUT', body: JSON.stringify(data) }, options),
  del: <T>(path: string, query?: PageQuery, options?: RequestOptions) =>
    request<T>(path, query, { method: 'DELETE' }, options),
};

/** 业务 API（401 会清登录态并跳登录页）。 */
export const api = {
  get: <T>(path: string, query?: PageQuery) => bare.get<T>(path, query),
  post: <T>(path: string, data?: unknown, query?: PageQuery) => bare.post<T>(path, data, query),
  patch: <T>(path: string, data: unknown, query?: PageQuery) => bare.patch<T>(path, data, query),
  put: <T>(path: string, data: unknown, query?: PageQuery) => bare.put<T>(path, data, query),
  del: <T>(path: string, query?: PageQuery) => bare.del<T>(path, query),
};

/** 登录：成功写入身份与 CSRF token；失败不触发全局跳登录。 */
export function login(username: string, password: string): Promise<AdminIdentity> {
  return bare.post<AdminIdentity>('/admin/auth/login', { username, password }, undefined, { authEndpoint: true })
    .then((identity) => {
      setIdentity(identity);
      return identity;
    });
}

/** 查询当前会话（页面刷新后用）；未登录返回 null，不抛错。 */
export async function fetchSession(): Promise<AdminIdentity | null> {
  try {
    const identity = await bare.get<AdminIdentity>('/admin/auth/session', undefined, { authEndpoint: true });
    setIdentity(identity);
    return identity;
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) {
      setIdentity(null);
      return null;
    }
    throw error;
  }
}

export function logout(): Promise<void> {
  return bare.post<void>('/admin/auth/logout', undefined, undefined, { authEndpoint: true })
    .finally(() => setIdentity(null));
}
