import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert, Button, Form, Input, Modal, Popconfirm, Select, Space, Table, Tag, Typography } from 'antd';
import type { TableProps } from 'antd';
import { ApiError, api } from '../../api/client';
import type { EnabledStatus, PageResult, PlatformUserRole, UserView } from '../../api/types';
import { useAdminIdentity } from '../../app/auth';

interface CreateUserForm {
  username: string;
  password: string;
  role: PlatformUserRole;
}

interface ResetPasswordForm {
  newPassword: string;
}

interface UpdateUserBody {
  status?: EnabledStatus;
  role?: PlatformUserRole;
}

function errorText(error: unknown, fallback: string): string {
  return error instanceof ApiError ? error.message : fallback;
}

/** 平台账号管理页：ADMIN 可创建、启停、切换 ADMIN/USER 并重置密码。 */
export function UsersPage() {
  const queryClient = useQueryClient();
  const identity = useAdminIdentity();
  const [createForm] = Form.useForm<CreateUserForm>();
  const [resetForm] = Form.useForm<ResetPasswordForm>();
  const [page, setPage] = useState(0);
  const [roleFilter, setRoleFilter] = useState<PlatformUserRole | undefined>();
  const [statusFilter, setStatusFilter] = useState<EnabledStatus | undefined>();
  const [keyword, setKeyword] = useState('');
  const [createOpen, setCreateOpen] = useState(false);
  const [resetTarget, setResetTarget] = useState<UserView | null>(null);
  const [error, setError] = useState<string | null>(null);

  const users = useQuery({
    queryKey: ['admin-users', page, roleFilter, statusFilter, keyword],
    queryFn: () =>
      api.get<PageResult<UserView>>('/admin/users', {
        page,
        size: 20,
        role: roleFilter,
        status: statusFilter,
        keyword: keyword.trim() || undefined,
      }),
  });

  const createUser = useMutation({
    mutationFn: (body: CreateUserForm) => api.post<UserView>('/admin/users', body),
    onSuccess: () => {
      setCreateOpen(false);
      createForm.resetFields();
      void queryClient.invalidateQueries({ queryKey: ['admin-users'] });
    },
    onError: (err) => setError(errorText(err, '创建平台账号失败')),
  });

  const updateUser = useMutation({
    mutationFn: ({ userId, body }: { userId: string; body: UpdateUserBody }) =>
      api.patch<UserView>(`/admin/users/${encodeURIComponent(userId)}`, body),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['admin-users'] }),
    onError: (err) => setError(errorText(err, '更新平台账号失败')),
  });

  const resetPassword = useMutation({
    mutationFn: ({ userId, newPassword }: { userId: string; newPassword: string }) =>
      api.post<void>(`/admin/users/${encodeURIComponent(userId)}/reset-password`, { newPassword }),
    onSuccess: () => {
      setResetTarget(null);
      resetForm.resetFields();
      void queryClient.invalidateQueries({ queryKey: ['admin-users'] });
    },
    onError: (err) => setError(errorText(err, '重置密码失败')),
  });

  const columns: TableProps<UserView>['columns'] = [
    { title: '用户 ID', dataIndex: 'userId', width: 110 },
    { title: '用户名', dataIndex: 'username' },
    {
      title: '角色',
      dataIndex: 'role',
      width: 140,
      render: (value: PlatformUserRole, record) => (
        <Select<PlatformUserRole>
          size="small"
          value={value}
          style={{ width: 110 }}
          options={[
            { value: 'ADMIN', label: 'ADMIN' },
            { value: 'USER', label: 'USER' },
          ]}
          loading={updateUser.isPending}
          onChange={(role) => updateUser.mutate({ userId: record.userId, body: { role } })}
        />
      ),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 110,
      render: (value: EnabledStatus) => <Tag color={value === 'ENABLED' ? 'green' : 'red'}>{value}</Tag>,
    },
    {
      title: '密码变更时间',
      dataIndex: 'passwordChangedAt',
      width: 210,
      render: (value?: string | null) => value ?? '初始密码',
    },
    {
      title: '操作',
      key: 'actions',
      width: 210,
      render: (_, record) => {
        const isSelf = identity !== null && String(identity.userId) === record.userId;
        const nextStatus: EnabledStatus = record.status === 'ENABLED' ? 'DISABLED' : 'ENABLED';
        return (
          <Space>
            <Popconfirm
              title={nextStatus === 'DISABLED' ? '确认禁用该平台账号？' : '确认启用该平台账号？'}
              onConfirm={() => updateUser.mutate({ userId: record.userId, body: { status: nextStatus } })}
              disabled={isSelf && nextStatus === 'DISABLED'}
            >
              <Button
                size="small"
                danger={nextStatus === 'DISABLED'}
                disabled={isSelf && nextStatus === 'DISABLED'}
                loading={updateUser.isPending}
              >
                {nextStatus === 'DISABLED' ? '禁用' : '启用'}
              </Button>
            </Popconfirm>
            <Button size="small" onClick={() => setResetTarget(record)}>
              重置密码
            </Button>
          </Space>
        );
      },
    },
  ];

  function handleCreate(values: CreateUserForm): void {
    setError(null);
    createUser.mutate(values);
  }

  function handleReset(values: ResetPasswordForm): void {
    if (!resetTarget) return;
    setError(null);
    resetPassword.mutate({ userId: resetTarget.userId, newPassword: values.newPassword });
  }

  return (
    <div className="gw-page">
      <div className="gw-page-header">
        <div>
          <Typography.Title level={3}>平台账号</Typography.Title>
          <Typography.Text type="secondary">最小角色模型 ADMIN/USER，不做细粒度 RBAC。</Typography.Text>
        </div>
        <Button type="primary" onClick={() => setCreateOpen(true)}>
          新建账号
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
      <div className="gw-toolbar">
        <Select<PlatformUserRole>
          allowClear
          placeholder="角色"
          value={roleFilter}
          style={{ width: 120 }}
          options={[
            { value: 'ADMIN', label: 'ADMIN' },
            { value: 'USER', label: 'USER' },
          ]}
          onChange={(value) => {
            setRoleFilter(value);
            setPage(0);
          }}
        />
        <Select<EnabledStatus>
          allowClear
          placeholder="状态"
          value={statusFilter}
          style={{ width: 130 }}
          options={[
            { value: 'ENABLED', label: 'ENABLED' },
            { value: 'DISABLED', label: 'DISABLED' },
          ]}
          onChange={(value) => {
            setStatusFilter(value);
            setPage(0);
          }}
        />
        <Input.Search
          allowClear
          placeholder="按用户名筛选"
          style={{ width: 240 }}
          onSearch={(value) => {
            setKeyword(value);
            setPage(0);
          }}
        />
      </div>
      <Table
        rowKey="userId"
        columns={columns}
        dataSource={users.data?.items ?? []}
        loading={users.isLoading}
        pagination={{
          current: page + 1,
          pageSize: 20,
          total: users.data?.total ?? 0,
          showSizeChanger: false,
          onChange: (nextPage) => setPage(nextPage - 1),
        }}
      />

      <Modal
        title="新建平台账号"
        open={createOpen}
        onCancel={() => setCreateOpen(false)}
        onOk={() => createForm.submit()}
        confirmLoading={createUser.isPending}
        destroyOnHidden
      >
        <Form<CreateUserForm>
          form={createForm}
          layout="vertical"
          initialValues={{ role: 'USER' }}
          onFinish={handleCreate}
        >
          <Form.Item name="username" label="用户名" rules={[{ required: true, message: '请输入用户名' }]}>
            <Input autoComplete="off" />
          </Form.Item>
          <Form.Item
            name="password"
            label="初始密码"
            rules={[
              { required: true, message: '请输入初始密码' },
              { min: 12, message: '密码至少 12 位' },
            ]}
          >
            <Input.Password autoComplete="new-password" />
          </Form.Item>
          <Form.Item name="role" label="角色" rules={[{ required: true }]}>
            <Select
              options={[
                { value: 'USER', label: 'USER（SSO 终端用户）' },
                { value: 'ADMIN', label: 'ADMIN（平台管理员）' },
              ]}
            />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title={resetTarget ? `重置密码：${resetTarget.username}` : '重置密码'}
        open={resetTarget !== null}
        onCancel={() => setResetTarget(null)}
        onOk={() => resetForm.submit()}
        confirmLoading={resetPassword.isPending}
        destroyOnHidden
      >
        <Alert
          type="warning"
          showIcon
          message="重置后目标账号的既有管理员会话会立即失效。"
          style={{ marginBottom: 16 }}
        />
        <Form<ResetPasswordForm> form={resetForm} layout="vertical" onFinish={handleReset}>
          <Form.Item
            name="newPassword"
            label="新密码"
            rules={[
              { required: true, message: '请输入新密码' },
              { min: 12, message: '密码至少 12 位' },
            ]}
          >
            <Input.Password autoComplete="new-password" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}
