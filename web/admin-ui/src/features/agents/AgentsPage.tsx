import { PagePlaceholder } from '../../components/PagePlaceholder';

export function AgentsPage() {
  return (
    <PagePlaceholder
      title="Agent 管理"
      phase="P1"
      description="CRUD；Prompt 多行编辑，模型下拉仅列启用模型，工具多选展示 enabled/available，记忆开关与数值上限校验。"
      endpoints={['GET/POST /admin/agents', 'PATCH/DELETE /admin/agents/{id}']}
    />
  );
}
