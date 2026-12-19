import { useSyncExternalStore } from 'react';

/**
 * 管理 Token 的唯一入口。首版：默认仅内存，刷新即失效；可选「仅本标签页记住」
 * 用 sessionStorage（绝不写 localStorage/URL/日志）。空闲 30 分钟自动锁定。
 * 未来接 Admin BFF 时只改本文件，页面无需感知 Token 来源。
 */
const SESSION_KEY = 'aigw.admin.token';
const IDLE_TIMEOUT_MS = 30 * 60 * 1000;

let token: string | null = null;
let lastActivity = Date.now();
const listeners = new Set<() => void>();

try {
  token = sessionStorage.getItem(SESSION_KEY);
} catch {
  // 隐私模式下 sessionStorage 可能不可用；退化为纯内存。
  token = null;
}

function emit(): void {
  listeners.forEach((listener) => listener());
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

function isIdle(): boolean {
  return Date.now() - lastActivity >= IDLE_TIMEOUT_MS;
}

export function getToken(): string | null {
  return isIdle() ? null : token;
}

export function touch(): void {
  lastActivity = Date.now();
}

export function enforceIdle(): void {
  if (token && isIdle()) {
    clearToken();
  }
}

export function setToken(value: string, rememberInSession = false): void {
  token = value.trim();
  lastActivity = Date.now();
  try {
    if (rememberInSession) {
      sessionStorage.setItem(SESSION_KEY, token);
    } else {
      sessionStorage.removeItem(SESSION_KEY);
    }
  } catch {
    // 忽略存储不可用，Token 仍在内存中可用。
  }
  emit();
}

export function clearToken(): void {
  token = null;
  try {
    sessionStorage.removeItem(SESSION_KEY);
  } catch {
    // ignore
  }
  emit();
}

export function useAdminToken(): string | null {
  return useSyncExternalStore(subscribe, getToken, () => null);
}
