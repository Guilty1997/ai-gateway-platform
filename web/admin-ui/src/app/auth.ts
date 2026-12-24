import { useSyncExternalStore } from 'react';
import type { PlatformUserRole } from '../api/types';

/**
 * 管理端登录态（账号密码 + HttpOnly Session Cookie）。
 * 前端不持有任何凭据：身份与 CSRF token 均由 GET /admin/auth/session 获取，
 * Cookie 由浏览器同源自动携带且 HttpOnly，JS 读不到。
 * 空闲 30 分钟由服务端 Session 超时承担；前端只在 401 时清状态并跳登录。
 */
export interface AdminIdentity {
  userId: number;
  username: string;
  role: PlatformUserRole;
  csrfToken: string;
}

let identity: AdminIdentity | null = null;
const listeners = new Set<() => void>();

function emit(): void {
  listeners.forEach((listener) => listener());
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function getIdentity(): AdminIdentity | null {
  return identity;
}

export function setIdentity(value: AdminIdentity | null): void {
  identity = value;
  emit();
}

export function getCsrfToken(): string | null {
  return identity?.csrfToken ?? null;
}

/**
 * 订阅管理端登录态；用 useSyncExternalStore 保证 401 清状态与登录写入触发组件重渲染。
 * 服务端渲染快照固定返回 null（管理端仅浏览器运行）。
 */
export function useAdminIdentity(): AdminIdentity | null {
  return useSyncExternalStore(subscribe, getIdentity, () => null);
}
