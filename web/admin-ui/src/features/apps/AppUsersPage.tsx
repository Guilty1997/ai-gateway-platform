import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert, Button, Form, Input, Modal, Popconfirm, Select, Space, Table, Tag, Typography } from 'antd';
import type { TableProps } from 'antd';
import { useParams } from 'react-router-dom';
import { ApiError, api } from '../../api/client';
import type { AppUserUpsertRequest, AppUserView, EnabledStatus, PageResult } from '../../api/types';

interface AppUserForm {
  openId: string;
  displayName?: string;
  status: EnabledStatus;
}

function errorText(error: unknown, fallback: string): string {
  return error instanceof ApiError ? error.message : fallback;
}

/** 应用详情下的业务用户注册表管理页。 */
export function AppUsersPage() {
  const { appId } = useParams<{ appId: string }>();
  const queryClient = useQueryClient();
  const [form] = Form.useForm<AppUserForm>();
  const [page, setPage] = useState(0);
  const [statusFilter, setStatusFilter] = useState<EnabledStatus | undefined>();
  const [keyword, setKeyword] = useState('');
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<AppUserView | null>(null);
  const [error, setError] = useState<string | null>(null);

  const users = useQuery({
    queryKey: ['app-users', appId, page, statusFilter, keyword],
    enabled: Boolean(appId),
    queryFn: () =>
      api.get<PageResult<AppUserView>>(`/admin/apps/${encodeURIComponent(appId ?? '')}/users`, {
        page,
        size: 20,
        status: statusFilter,
        keyword: keyword.trim() || undefined,
      }),
  });

  const upsert = useMutation({
    mutationFn: ({ openId, body }: { openId: string; body: AppUserUpsertRequest }) =>
      api.put<AppUserView>(`/admin/apps/${encodeURIComponent(appId ?? '')}/users/${encodeURIComponent(openId)}`, body),
    onSuccess: () => {
      setModalOpen(false);
      setEditing(null);
      form.resetFields();
      void queryClient.invalidateQueries({ queryKey: ['app-users', appId] });
    },
    onError: (err) => setError(errorText(err, '保存业务用户失败')),
  });

  if (!appId) {
    return (
      <div className="gw-page">
        <Alert type="error" showIcon message="缺少 appId" />
      </div>
    );
  }

  const columns: TableProps<AppUserView>['columns'] = [
    { title: 'openId', dataIndex: 'openId' },
    {
      title: '显示名称',
      dataIndex: 'displayName',
      render: (value?: string | null) => value || '—',
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 110,
      render: (value: EnabledStatus) => <Tag color={value === 'ENABLED' ? 'green' : 'red'}>{value}</Tag>,
    },
    {
      title: '更新时间',
      dataIndex: 'updatedAt',
      width: 210,
      render: (value?: string) => value ?? '—',
    },
    {
      title: '操作',
      key: 'actions',
      width: 180,
      render: (_, record) => {
        const nextStatus: EnabledStatus = record.status === 'ENABLED' ? 'DISABLED' : 'ENABLED';
        return (
          <Space>
            <Button
              size="small"
              onClick={() => {
                setEditing(record);
                form.setFieldsValue({
                  openId: record.openId,
                  displayName: record.displayName ?? undefined,
                  status: record.status,
                });
                setModalOpen(true);
              }}
            >
              编辑
            </Button>
            <Popconfirm
              title={nextStatus === 'DISABLED' ? '确认禁用该业务用户？' : '确认启用该业务用户？'}
              onConfirm={() =>
                upsert.mutate({
                  openId: record.openId,
                  body: { displayName: record.displayName, status: nextStatus },
                })
              }
            >
              <Button size="small" danger={nextStatus === 'DISABLED'} loading={upsert.isPending}>
                {nextStatus === 'DISABLED' ? '禁用' : '启用'}
              </Button>
            </Popconfirm>
          </Space>
        );
      },
    },
  ];

  function openCreate(): void {
    setEditing(null);
    form.resetFields();
    form.setFieldsValue({ status: 'ENABLED' });
    setModalOpen(true);
  }

  function handleSubmit(values: AppUserForm): void {
    setError(null);
    upsert.mutate({
      openId: values.openId.trim(),
      body: {
        displayName: values.displayName?.trim() || null,
        status: values.status,
      },
    });
  }

  return (
    <div className="gw-page">
      <div className="gw-page-header">
        <div>
          <Typography.Title level={3}>业务用户</Typography.Title>
          <Typography.Text type="secondary">应用：{appId}</Typography.Text>
        </div>
        <Button type="primary" onClick={openCreate}>
          新增业务用户
        </Button>
      </div>
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        message="业务系统也可通过 POST /api/app/users/sync 使用应用签名批量同步本 app 的业务用户；单次最多 500 条。"
      />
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
          placeholder="按 openId 或显示名称筛选"
          style={{ width: 280 }}
          onSearch={(value) => {
            setKeyword(value);
            setPage(0);
          }}
        />
      </div>
      <Table
        rowKey="id"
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
        title={editing ? '编辑业务用户' : '新增业务用户'}
        open={modalOpen}
        onCancel={() => {
          setModalOpen(false);
          setEditing(null);
        }}
        onOk={() => form.submit()}
        confirmLoading={upsert.isPending}
        destroyOnHidden
      >
        <Form<AppUserForm> form={form} layout="vertical" onFinish={handleSubmit}>
          <Form.Item
            name="openId"
            label="openId"
            rules={[
              { required: true, message: '请输入 openId' },
              {
                pattern: /^[A-Za-z0-9_.:@-]{1,128}$/,
                message: 'openId 仅允许字母、数字及 _ . : @ -，长度 1..128',
              },
            ]}
          >
            <Input disabled={editing !== null} />
          </Form.Item>
          <Form.Item name="displayName" label="显示名称">
            <Input maxLength={128} />
          </Form.Item>
          <Form.Item name="status" label="状态" rules={[{ required: true }]}>
            <Select
              options={[
                { value: 'ENABLED', label: 'ENABLED' },
                { value: 'DISABLED', label: 'DISABLED' },
              ]}
            />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}
