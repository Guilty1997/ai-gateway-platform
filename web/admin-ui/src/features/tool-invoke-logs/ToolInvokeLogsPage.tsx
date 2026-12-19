import { PagePlaceholder } from '../../components/PagePlaceholder';

export function ToolInvokeLogsPage() {
  return (
    <PagePlaceholder
      title="工具审计"
      phase="P2"
      description="按 (invocationId, callSeq) 归组展示 STARTED 与终态行；crashSuspect 仅标识只有 STARTED 的组，大 result 懒加载/截断展示并可复制。"
      endpoints={['GET /admin/tool-invoke-logs']}
    />
  );
}
