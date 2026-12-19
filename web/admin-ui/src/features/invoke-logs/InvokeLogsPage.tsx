import { PagePlaceholder } from '../../components/PagePlaceholder';

export function InvokeLogsPage() {
  return (
    <PagePlaceholder
      title="调用日志"
      phase="P2"
      description="按 app / openId / agent / 状态 / 时间过滤并分页；详情展示 token_estimated、error_code、tool_rounds、latency，内容用只读 CodeMirror 渲染。"
      endpoints={['GET /admin/invoke-logs']}
    />
  );
}
