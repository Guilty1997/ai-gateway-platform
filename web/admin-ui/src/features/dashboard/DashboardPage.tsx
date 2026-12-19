import { PagePlaceholder } from '../../components/PagePlaceholder';

export function DashboardPage() {
  return (
    <PagePlaceholder
      title="总览"
      phase="P1 / P2"
      description="展示今日请求数、token 用量、失败数与网关健康状态；不替代 Grafana，Prometheus 指标由监控系统直接抓取。"
      endpoints={['GET /admin/stats/tokens', 'GET /admin/invoke-logs?status=FAILED&size=5', 'GET /actuator/health']}
    />
  );
}
