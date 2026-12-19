import { Card, Space, Tag, Typography } from 'antd';

const { Title, Paragraph } = Typography;

interface PagePlaceholderProps {
  title: string;
  description: string;
  endpoints: string[];
  phase: string;
}

/** P0 骨架占位：P1/P2 落地页面时直接替换本组件，路由与鉴权无需改动。 */
export function PagePlaceholder({ title, description, endpoints, phase }: PagePlaceholderProps) {
  return (
    <div className="gw-page gw-placeholder">
      <div className="gw-page-header">
        <Title level={3}>{title}</Title>
        <Tag color="blue">{phase}</Tag>
      </div>
      <Card>
        <Paragraph>{description}</Paragraph>
        <Space wrap>
          {endpoints.map((item) => (
            <Tag key={item} className="gw-code">
              {item}
            </Tag>
          ))}
        </Space>
      </Card>
    </div>
  );
}
