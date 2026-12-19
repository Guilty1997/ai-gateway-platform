import { useState } from 'react';
import { Button, Space } from 'antd';
import CodeMirror from '@uiw/react-codemirror';
import { json } from '@codemirror/lang-json';

interface JsonViewerProps {
  value: string;
  height?: string;
}

/** 不信任的模型/工具内容只用只读 CodeMirror 渲染，禁止 dangerouslySetInnerHTML。 */
export function JsonViewer({ value, height = '240px' }: JsonViewerProps) {
  const [copied, setCopied] = useState(false);

  async function copy(): Promise<void> {
    await navigator.clipboard.writeText(value);
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1500);
  }

  return (
    <Space direction="vertical" style={{ width: '100%' }}>
      <Button size="small" onClick={() => void copy()}>
        {copied ? '已复制' : '复制 JSON'}
      </Button>
      <div style={{ border: '1px solid #e5e7eb', borderRadius: 6, overflow: 'hidden' }}>
        <CodeMirror
          value={value}
          height={height}
          extensions={[json()]}
          editable={false}
          basicSetup={{ foldGutter: false, highlightActiveLine: false }}
        />
      </div>
    </Space>
  );
}
