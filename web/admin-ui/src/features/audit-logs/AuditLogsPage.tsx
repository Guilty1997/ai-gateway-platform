import { PagePlaceholder } from '../../components/PagePlaceholder';

export function AuditLogsPage() {
  return (
    <PagePlaceholder
      title="管理审计"
      phase="P2"
      description="按 operator / action / resource / 时间过滤并分页；before/after 摘要已由后端脱敏，直接用只读 JSON 视图对比展示。"
      endpoints={['GET /admin/audit-logs']}
    />
  );
}
