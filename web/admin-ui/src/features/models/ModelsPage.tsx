import { PagePlaceholder } from '../../components/PagePlaceholder';

export function ModelsPage() {
  return (
    <PagePlaceholder
      title="模型配置"
      phase="P1"
      description="CRUD + 连通性测试；API Key 密码输入与脱敏展示，校验 contextWindow > maxOutputTokens，测试结果显示 ok / latencyMs / message。"
      endpoints={[
        'GET/POST /admin/models[/{id}]',
        'PATCH/DELETE /admin/models/{id}',
        'POST /admin/models/{id}/test',
      ]}
    />
  );
}
