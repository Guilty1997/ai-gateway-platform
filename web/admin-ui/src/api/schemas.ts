import { z } from 'zod';

/** 与后端管理 API 校验口径对齐：ID 字符串、数组、contextWindow > maxOutputTokens。 */

export const appSchema = z.object({
  name: z.string().trim().min(1, '应用名称不能为空'),
  ipWhitelist: z.array(z.string().trim().min(1)).default([]),
  redirectUris: z.array(z.url('回调地址必须是合法 URL')).default([]),
});

export const modelSchema = z
  .object({
    provider: z.string().trim().min(1),
    baseUrl: z.url('Base URL 必须是合法 URL'),
    apiKey: z.string().min(1, 'API Key 不能为空'),
    modelName: z.string().trim().min(1, '模型名不能为空'),
    timeoutMs: z.number().int().positive(),
    connectTimeoutMs: z.number().int().positive(),
    contextWindow: z.number().int().positive(),
    maxOutputTokens: z.number().int().positive(),
    enabled: z.boolean().default(true),
  })
  .refine((value) => value.contextWindow > value.maxOutputTokens, {
    message: 'contextWindow 必须大于 maxOutputTokens',
    path: ['contextWindow'],
  });

export const agentSchema = z
  .object({
    name: z.string().trim().min(1, 'Agent 名称不能为空'),
    systemPrompt: z.string().min(1, 'System Prompt 不能为空'),
    modelId: z.string().min(1, '请选择模型'),
    toolIds: z.array(z.string()).default([]),
    memoryEnabled: z.boolean().default(true),
    maxToolRounds: z.number().int().min(0),
    maxHistoryMessages: z.number().int().min(0),
    maxHistoryTokens: z.number().int().min(0),
    enabled: z.boolean().default(true),
  })
  .refine((value) => !value.memoryEnabled || (value.maxHistoryMessages > 0 && value.maxHistoryTokens > 0), {
    message: '开启记忆时，历史上限必须大于 0',
    path: ['maxHistoryMessages'],
  });

export type AppForm = z.infer<typeof appSchema>;
export type ModelForm = z.infer<typeof modelSchema>;
export type AgentForm = z.infer<typeof agentSchema>;
