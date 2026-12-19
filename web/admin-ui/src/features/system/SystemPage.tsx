import { PagePlaceholder } from '../../components/PagePlaceholder';

export function SystemPage() {
  return (
    <PagePlaceholder
      title="系统信息"
      phase="P2"
      description="展示版本与健康状态；不提供配置写入，不展示任何密钥。"
      endpoints={['GET /actuator/health', 'GET /actuator/info']}
    />
  );
}
