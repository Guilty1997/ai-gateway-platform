import { useEffect, useState } from 'react';
import { Alert, Button, Card, Checkbox, Form, Input, Typography } from 'antd';
import { useNavigate } from 'react-router-dom';
import { ApiError, verifyToken } from '../../api/client';
import { getToken } from '../../app/auth';

const { Title, Paragraph, Text } = Typography;

interface UnlockForm {
  token: string;
  rememberInSession: boolean;
}

export function UnlockPage() {
  const navigate = useNavigate();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (getToken()) navigate('/dashboard', { replace: true });
  }, [navigate]);

  async function submit(values: UnlockForm): Promise<void> {
    setBusy(true);
    setError(null);
    try {
      await verifyToken(values.token, values.rememberInSession);
      navigate('/dashboard', { replace: true });
    } catch (err) {
      if (err instanceof ApiError) {
        setError(
          err.status === 401
            ? 'Token 无效或已过期，请重新输入（401）。'
            : `${err.message}${err.requestId ? `（requestId: ${err.requestId}）` : ''}`,
        );
      } else {
        setError('无法连接管理接口，请确认 Nginx 反代与网关管理端口可用。');
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="gw-unlock">
      <Card className="gw-unlock-card" title={<Title level={4}>管理台解锁</Title>}>
        <Paragraph type="secondary">
          输入 <Text code>GATEWAY_ADMIN_TOKEN</Text>。默认只保存在内存，刷新页面即失效；不要使用 localStorage。
        </Paragraph>
        {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
        <Form<UnlockForm> layout="vertical" initialValues={{ rememberInSession: false }} onFinish={(v) => void submit(v)}>
          <Form.Item
            name="token"
            label="管理 Token"
            rules={[{ required: true, message: '请输入管理 Token' }]}
          >
            <Input.Password autoComplete="off" placeholder="粘贴 GATEWAY_ADMIN_TOKEN" />
          </Form.Item>
          <Form.Item name="rememberInSession" valuePropName="checked">
            <Checkbox>仅本标签页记住（sessionStorage，关闭标签页即清除）</Checkbox>
          </Form.Item>
          <Button type="primary" htmlType="submit" block loading={busy}>
            解锁管理台
          </Button>
        </Form>
      </Card>
    </div>
  );
}
