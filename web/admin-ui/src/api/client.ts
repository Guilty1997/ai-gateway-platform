import { clearToken, getToken, setToken, touch } from '../app/auth';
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

async function request<T>(path: string, query: PageQuery | undefined, init: RequestInit = {}): Promise<T> {
  const token = getToken();
  if (!token) {
    throw new ApiError({ code: '40101', message: '管理 Token 未解锁，请先在解锁页输入' }, 401);
  }
  touch();

  let response: Response;
  try {
    response = await fetch(buildUrl(path, query), {
      ...init,
      headers: {
        Accept: 'application/json',
        'Content-Type': 'application/json',
        Authorization: `Bearer ${token}`,
        ...(init.headers ?? {}),
      },
    });
  } catch {
    throw new ApiError({ code: 'NETWORK', message: '网络异常或管理台不可达' }, 0);
  }

  const body = (await response.json().catch(() => null)) as (T & Partial<ApiErrorBody>) | null;
  if (response.status === 401) {
    clearToken();
    throw new ApiError({ code: '40101', message: '管理 Token 无效或已过期，请重新解锁', requestId: body?.requestId }, 401);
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

export const api = {
  get: <T>(path: string, query?: PageQuery) => request<T>(path, query, { method: 'GET' }),
  post: <T>(path: string, data?: unknown, query?: PageQuery) =>
    request<T>(path, query, { method: 'POST', body: data === undefined ? undefined : JSON.stringify(data) }),
  patch: <T>(path: string, data: unknown, query?: PageQuery) =>
    request<T>(path, query, { method: 'PATCH', body: JSON.stringify(data) }),
  put: <T>(path: string, data: unknown, query?: PageQuery) =>
    request<T>(path, query, { method: 'PUT', body: JSON.stringify(data) }),
  del: <T>(path: string, query?: PageQuery) => request<T>(path, query, { method: 'DELETE' }),
};

/** 解锁校验：先写 Token 再发一个最小管理请求；失败必须清空。 */
export async function verifyToken(token: string, rememberInSession = false): Promise<void> {
  setToken(token, rememberInSession);
  try {
    await api.get('/admin/apps', { page: 0, size: 1 });
  } catch (error) {
    clearToken();
    throw error;
  }
}
