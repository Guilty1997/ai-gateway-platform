import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert, Button, Drawer, Form, Input, Popconfirm, Space, Table, Tag, Typography } from 'antd';
import type { TableProps } from 'antd';
import { useNavigate } from 'react-router-dom';
import { ApiError, api } from '../../api/client';
import type { AppCreateRequest, AppUserAuthMode, AppView, PageResult, SecretResult } from '../../api/types';
import { appSchema } from '../../api/schemas';
import { SecretModal } from '../../components/SecretModal';

interface AppFormValues {
  name: string;
  ipWhitelist: string;
  redirectUris: string;
}

function lines(value: string | undefined): string[] {
  return (value ?? '')
    .split(/[\n,]/)
    .map((item) => item.trim())
    .filter(Boolean);
}

export function AppsPage() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [form] = Form.useForm<AppFormValues>();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [secret, setSecret] = useState<SecretResult | null>(null);
  const [error, setError] = useState<string | null>(null);

  const apps = useQuery({
    queryKey: ['apps'],
    queryFn: () => api.get<PageResult<AppView>>('/admin/apps', { page: 0, size: 100 }),
  });

  const create = useMutation({
    mutationFn: (body: AppCreateRequest) => api.post<SecretResult>('/admin/apps', body),
    onSuccess: (result) => {
      setDrawerOpen(false);
      form.resetFields();
      setSecret(result);
      void queryClient.invalidateQueries({ queryKey: ['apps'] });
    },
    onError: (err) => setError(err instanceof ApiError ? err.message : '创建失败'),
  });

  const resetSecret = useMutation({
    mutationFn: (appId: string) => api.post<SecretResult>(`/admin/apps/${encodeURIComponent(appId)}/secret/reset`),
    onSuccess: (result) => setSecret(result),
    onError: (err) => setError(err instanceof ApiError ? err.message : '重置 Secret 失败'),
  });

  const columns: TableProps<AppView>['columns'] = [
    { title: 'App ID', dataIndex: 'appId', width: 190 },
    { title: '名称', dataIndex: 'name' },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (value: AppView['status']) => <Tag color={value === 'ENABLED' ? 'green' : 'red'}>{value}</Tag>,
    },
    {
      title: '业务用户准入',
      dataIndex: 'userAuthMode',
      width: 150,
      render: (value?: AppUserAuthMode) => {
        const mode = value ?? 'ENFORCED';
        return <Tag color={mode === 'ENFORCED' ? 'blue' : 'orange'}>{mode}</Tag>;
      },
    },
    {
      title: 'IP 白名单',
      dataIndex: 'ipWhitelist',
      render: (value: string[]) => value?.map((item) => <Tag key={item}>{item}</Tag>),
    },
    {
      title: '操作',
      key: 'actions',
      width: 240,
      render: (_, record) => (
        <Space>
          <Button size="small" onClick={() => navigate(`/apps/${encodeURIComponent(record.appId)}/users`)}>
            业务用户
          </Button>
          <Popconfirm title="重置后旧 Secret 立即失效，确认继续？" onConfirm={() => resetSecret.mutate(record.appId)}>
            <Button size="small" danger loading={resetSecret.isPending}>
              重置 Secret
            </Button>
          </Popconfirm>
        </Space>
      ),
    },
  ];

  async function onCreate(values: AppFormValues): Promise<void> {
    setError(null);
    const parsed = appSchema.safeParse({
      name: values.name,
      ipWhitelist: lines(values.ipWhitelist),
      redirectUris: lines(values.redirectUris),
    });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? '表单校验失败');
      return;
    }
    create.mutate(parsed.data);
  }

  return (
    <div className="gw-page">
      <div className="gw-page-header">
        <Typography.Title level={3}>应用管理</Typography.Title>
        <Button type="primary" onClick={() => setDrawerOpen(true)}>
          新建应用
        </Button>
      </div>
      {error && (
        <Alert
          type="error"
          showIcon
          message={error}
          closable
          onClose={() => setError(null)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table
        rowKey="appId"
        columns={columns}
        dataSource={apps.data?.items ?? []}
        loading={apps.isLoading}
        pagination={false}
      />

      <Drawer title="新建应用" open={drawerOpen} onClose={() => setDrawerOpen(false)} width={520} destroyOnHidden>
        <Form form={form} layout="vertical" onFinish={(v) => void onCreate(v)}>
          <Form.Item name="name" label="应用名称" rules={[{ required: true, message: '请输入应用名称' }]}>
            <Input />
          </Form.Item>
          <Form.Item name="ipWhitelist" label="IP / CIDR 白名单（每行一条，留空表示不限制）">
            <Input.TextArea rows={4} placeholder={'10.0.0.0/8\n192.168.1.10'} />
          </Form.Item>
          <Form.Item name="redirectUris" label="SSO 回调地址（每行一条）">
            <Input.TextArea rows={4} placeholder="https://biz.example.com/sso/cb" />
          </Form.Item>
          <Space>
            <Button type="primary" htmlType="submit" loading={create.isPending}>
              创建
            </Button>
            <Button onClick={() => setDrawerOpen(false)}>取消</Button>
          </Space>
        </Form>
      </Drawer>

      <SecretModal secret={secret} onClose={() => setSecret(null)} />
    </div>
  );
}
