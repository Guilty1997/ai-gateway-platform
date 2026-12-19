import { useState } from 'react';
import { Alert, Button, Card, Form, Input, Typography } from 'antd';
import { useNavigate } from 'react-router-dom';
import { ApiError, login } from '../../api/client';
import { useAdminIdentity } from '../../app/auth';

const { Title, Paragraph, Text } = Typography;

interface LoginForm {
  username: string;
  password: string;
}

export function LoginPage() {
  const navigate = useNavigate();
  const identity = useAdminIdentity();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(values: LoginForm): Promise<void> {
    setBusy(true);
    setError(null);
    try {
      await login(values.username.trim(), values.password);
      navigate('/dashboard', { replace: true });
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.code === '40113' || err.status === 429) {
          setError('登录失败次数过多，账号已临时锁定，请稍后再试。');
        } else if (err.code === '40112') {
          setError('用户名或密码错误。');
        } else {
          setError(`${err.message}${err.requestId ? `（requestId: ${err.requestId}）` : ''}`);
        }
      } else {
        setError('无法连接管理接口，请确认管理台服务可用。');
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="gw-unlock">
      <Card className="gw-unlock-card" title={<Title level={4}>管理台登录</Title>}>
        <Paragraph type="secondary">
          使用平台管理员账号登录。凭据由服务端校验，浏览器仅保留 HttpOnly Session Cookie。
        </Paragraph>
        {identity && (
          <Paragraph>
            当前已登录：<Text code>{identity.username}</Text>
          </Paragraph>
        )}
        {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
        <Form<LoginForm> layout="vertical" onFinish={(v) => void submit(v)}>
          <Form.Item name="username" label="用户名" rules={[{ required: true, message: '请输入用户名' }]}>
            <Input autoComplete="username" placeholder="管理员用户名" />
          </Form.Item>
          <Form.Item name="password" label="密码" rules={[{ required: true, message: '请输入密码' }]}>
            <Input.Password autoComplete="current-password" placeholder="密码" />
          </Form.Item>
          <Button type="primary" htmlType="submit" block loading={busy}>
            登录
          </Button>
        </Form>
      </Card>
    </div>
  );
}
