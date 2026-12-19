import { PagePlaceholder } from '../../components/PagePlaceholder';

export function ToolsPage() {
  return (
    <PagePlaceholder
      title="工具管理"
      phase="P1"
      description="展示扫描生成的元数据（只读）与 available / enabled 状态；启停需二次确认，修改后运行时实时生效。"
      endpoints={['GET /admin/tools', 'PATCH /admin/tools/{toolName}']}
    />
  );
}
