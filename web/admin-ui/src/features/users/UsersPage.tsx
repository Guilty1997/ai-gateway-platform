import { PagePlaceholder } from '../../components/PagePlaceholder';

export function UsersPage() {
  return (
    <PagePlaceholder
      title="平台用户"
      phase="P2"
      description="只读列表（当前无创建/重置接口）；展示 SSO 相关用户与状态，不展示 password_hash。"
      endpoints={['GET /admin/users']}
    />
  );
}
