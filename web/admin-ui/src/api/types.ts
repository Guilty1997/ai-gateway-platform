/**
 * 管理 API 的手写契约类型（所有 ID 均为 string，避免 JS 大整数精度丢失）。
 * OpenAPI 暴露后由 openapi-typescript 生成替换。
 */

export interface ApiErrorBody {
  code: string;
  message: string;
  requestId?: string | null;
}

export interface PageQuery {
  page?: number;
  size?: number;
  [key: string]: string | number | boolean | null | undefined | string[];
}

export interface PageResult<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

export type EnabledStatus = 'ENABLED' | 'DISABLED';
export type PlatformUserRole = 'ADMIN' | 'USER';
export type AppUserAuthMode = 'ENFORCED' | 'PASSTHROUGH';

export interface AppView {
  appId: string;
  name: string;
  status: EnabledStatus;
  userAuthMode?: AppUserAuthMode;
  secretMasked?: string;
  ipWhitelist: string[];
  redirectUris: string[];
  agentIds?: string[];
  createdAt?: string;
}

export interface AppCreateRequest {
  name: string;
  ipWhitelist: string[];
  redirectUris: string[];
}

export interface SecretResult {
  appId: string;
  secret: string;
}

export interface ModelView {
  id: string;
  provider: string;
  baseUrl: string;
  apiKeyMasked?: string;
  modelName: string;
  timeoutMs: number;
  connectTimeoutMs: number;
  contextWindow: number;
  maxOutputTokens: number;
  enabled: boolean;
}

export interface ModelTestResult {
  ok: boolean;
  latencyMs?: number;
  message?: string;
}

export interface AgentView {
  id: string;
  name: string;
  systemPrompt: string;
  modelId: string;
  toolIds: string[];
  memoryEnabled: boolean;
  maxToolRounds: number;
  maxHistoryMessages: number;
  maxHistoryTokens: number;
  enabled: boolean;
}

export interface ToolView {
  toolName: string;
  description: string;
  methodSignature: string;
  available: boolean;
  enabled: boolean;
  paramSchema?: unknown;
}

export interface InvokeLog {
  invocationId: string;
  appId: string;
  openId: string;
  agentId: string;
  status: string;
  errorCode?: string;
  tokenEstimated?: number;
  toolRounds?: number;
  latencyMs?: number;
  createdAt: string;
}

export interface ToolInvokeLogRow {
  invocationId: string;
  callSeq: number;
  callId: string;
  toolName: string;
  status: string;
  result?: string;
  arguments?: string;
  errorText?: string;
  createdAt: string;
}

export interface ToolInvokeGroup {
  invocationId: string;
  callSeq: number;
  crashSuspect: boolean;
  rows: ToolInvokeLogRow[];
}

export interface AuditLog {
  id: string;
  operator: string;
  action: string;
  resourceType: string;
  resourceId: string;
  result?: string;
  sourceIp?: string;
  beforeSummary?: unknown;
  afterSummary?: unknown;
  createdAt: string;
}

export interface TokenStats {
  appId: string;
  requests: number;
  tokenIn: number;
  tokenOut: number;
  estimatedCount: number;
}

export interface UserView {
  userId: string;
  username: string;
  role: PlatformUserRole;
  status: EnabledStatus;
  passwordChangedAt?: string | null;
  createdAt?: string;
  updatedAt?: string;
}

export interface AppUserView {
  id: string;
  appId: string;
  openId: string;
  displayName?: string | null;
  status: EnabledStatus;
  platformUserId?: string | null;
  createdAt?: string;
  updatedAt?: string;
}

export interface AppUserUpsertRequest {
  displayName?: string | null;
  status: EnabledStatus;
}
