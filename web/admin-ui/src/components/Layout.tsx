import type { MenuProps } from 'antd';
import { Button, Layout as AntLayout, Menu, Space, Tag, Tooltip } from 'antd';
import {
  ApiOutlined,
  AppstoreOutlined,
  AuditOutlined,
  DashboardOutlined,
  ExperimentOutlined,
  FileSearchOutlined,
  LockOutlined,
  SettingOutlined,
  ToolOutlined,
  UserOutlined,
} from '@ant-design/icons';
import { Outlet, useLocation, useNavigate } from 'react-router-dom';
import { logout } from '../api/client';
import { useAdminIdentity } from '../app/auth';

const { Header, Sider, Content } = AntLayout;

const items: MenuProps['items'] = [
  { key: '/dashboard', icon: <DashboardOutlined />, label: '总览' },
  { key: '/apps', icon: <AppstoreOutlined />, label: '应用管理' },
  { key: '/models', icon: <ExperimentOutlined />, label: '模型配置' },
  { key: '/agents', icon: <ApiOutlined />, label: 'Agent 管理' },
  { key: '/tools', icon: <ToolOutlined />, label: '工具管理' },
  { key: '/invoke-logs', icon: <FileSearchOutlined />, label: '调用日志' },
  { key: '/tool-invoke-logs', icon: <FileSearchOutlined />, label: '工具审计' },
  { key: '/audit-logs', icon: <AuditOutlined />, label: '管理审计' },
  { key: '/users', icon: <UserOutlined />, label: '平台用户' },
  { key: '/system', icon: <SettingOutlined />, label: '系统信息' },
];

export function Layout() {
  const location = useLocation();
  const navigate = useNavigate();
  const identity = useAdminIdentity();
  const selectedKey = location.pathname.startsWith('/apps/') ? '/apps' : location.pathname;

  return (
    <AntLayout style={{ minHeight: '100%' }}>
      <Sider width={216} theme="light" style={{ borderRight: '1px solid #f0f0f0' }}>
        <div style={{ height: 56, display: 'grid', placeItems: 'center', fontWeight: 600 }}>AI 网关管理台</div>
        <Menu mode="inline" items={items} selectedKeys={[selectedKey]} onClick={({ key }) => navigate(key)} />
      </Sider>
      <AntLayout>
        <Header
          style={{
            background: '#fff',
            borderBottom: '1px solid #f0f0f0',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '0 24px',
          }}
        >
          <Tag color="geekblue">内部系统 · 仅内网访问</Tag>
          <Space>
            {identity && <Tag icon={<UserOutlined />}>{identity.username}</Tag>}
            <Tooltip title="退出登录（服务端会话失效）">
              <Button
                icon={<LockOutlined />}
                onClick={() => {
                  void logout().finally(() => navigate('/login', { replace: true }));
                }}
              >
                退出登录
              </Button>
            </Tooltip>
          </Space>
        </Header>
        <Content style={{ background: '#f5f6f8' }}>
          <Outlet />
        </Content>
      </AntLayout>
    </AntLayout>
  );
}
