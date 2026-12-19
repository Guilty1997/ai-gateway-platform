import { lazy, Suspense, useEffect } from 'react';
import type { ReactNode } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Spin } from 'antd';
import { Layout } from '../components/Layout';
import { UnlockPage } from '../features/unlock/UnlockPage';
import { enforceIdle, useAdminToken } from './auth';

const DashboardPage = lazy(() => import('../features/dashboard/DashboardPage').then((m) => ({ default: m.DashboardPage })));
const AppsPage = lazy(() => import('../features/apps/AppsPage').then((m) => ({ default: m.AppsPage })));
const ModelsPage = lazy(() => import('../features/models/ModelsPage').then((m) => ({ default: m.ModelsPage })));
const AgentsPage = lazy(() => import('../features/agents/AgentsPage').then((m) => ({ default: m.AgentsPage })));
const ToolsPage = lazy(() => import('../features/tools/ToolsPage').then((m) => ({ default: m.ToolsPage })));
const InvokeLogsPage = lazy(() =>
  import('../features/invoke-logs/InvokeLogsPage').then((m) => ({ default: m.InvokeLogsPage })),
);
const ToolInvokeLogsPage = lazy(() =>
  import('../features/tool-invoke-logs/ToolInvokeLogsPage').then((m) => ({ default: m.ToolInvokeLogsPage })),
);
const AuditLogsPage = lazy(() =>
  import('../features/audit-logs/AuditLogsPage').then((m) => ({ default: m.AuditLogsPage })),
);
const UsersPage = lazy(() => import('../features/users/UsersPage').then((m) => ({ default: m.UsersPage })));
const SystemPage = lazy(() => import('../features/system/SystemPage').then((m) => ({ default: m.SystemPage })));

function RequireUnlock({ children }: { children: ReactNode }) {
  const token = useAdminToken();
  return token ? <>{children}</> : <Navigate to="/unlock" replace />;
}

function Loading() {
  return (
    <div style={{ display: 'grid', placeItems: 'center', height: '60vh' }}>
      <Spin size="large" />
    </div>
  );
}

export function App() {
  useEffect(() => {
    const timer = window.setInterval(enforceIdle, 60_000);
    return () => window.clearInterval(timer);
  }, []);

  return (
    <BrowserRouter>
      <Suspense fallback={<Loading />}>
        <Routes>
          <Route path="/unlock" element={<UnlockPage />} />
          <Route
            element={
              <RequireUnlock>
                <Layout />
              </RequireUnlock>
            }
          >
            <Route index element={<Navigate to="/dashboard" replace />} />
            <Route path="/dashboard" element={<DashboardPage />} />
            <Route path="/apps" element={<AppsPage />} />
            <Route path="/models" element={<ModelsPage />} />
            <Route path="/agents" element={<AgentsPage />} />
            <Route path="/tools" element={<ToolsPage />} />
            <Route path="/invoke-logs" element={<InvokeLogsPage />} />
            <Route path="/tool-invoke-logs" element={<ToolInvokeLogsPage />} />
            <Route path="/audit-logs" element={<AuditLogsPage />} />
            <Route path="/users" element={<UsersPage />} />
            <Route path="/system" element={<SystemPage />} />
          </Route>
          <Route path="*" element={<Navigate to="/dashboard" replace />} />
        </Routes>
      </Suspense>
    </BrowserRouter>
  );
}
