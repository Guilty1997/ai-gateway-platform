import { Alert, Modal, Space, Typography } from 'antd';
import type { SecretResult } from '../api/types';

const { Paragraph, Text } = Typography;

interface SecretModalProps {
  secret: SecretResult | null;
  onClose: () => void;
}

/** secret 仅在创建/重置后显示一次；关闭后父组件必须清空状态。 */
export function SecretModal({ secret, onClose }: SecretModalProps) {
  return (
    <Modal open={secret !== null} title="请保存 Secret（只显示一次）" onCancel={onClose} footer={null} destroyOnHidden>
      <Alert type="warning" showIcon message="关闭后无法再次查看明文；请立即复制并保存到安全位置。" />
      {secret && (
        <Space direction="vertical" style={{ width: '100%', marginTop: 16 }}>
          <Text type="secondary">App ID：{secret.appId}</Text>
          <Paragraph copyable code style={{ wordBreak: 'break-all' }}>
            {secret.secret}
          </Paragraph>
        </Space>
      )}
    </Modal>
  );
}
