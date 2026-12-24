import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { LoginPage } from './LoginPage';
import { setIdentity } from '../../app/auth';

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function renderLogin() {
  return render(
    <MemoryRouter initialEntries={['/login']}>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/dashboard" element={<div>dashboard-page</div>} />
      </Routes>
    </MemoryRouter>,
  );
}

function submit(username: string, password: string): void {
  fireEvent.change(screen.getByPlaceholderText('管理员用户名'), { target: { value: username } });
  fireEvent.change(screen.getByPlaceholderText('密码'), { target: { value: password } });
  fireEvent.click(screen.getByRole('button', { name: /登\s*录/ }));
}

describe('LoginPage', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    setIdentity(null);
  });

  it('用户名或密码错误时展示统一错误提示', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        jsonResponse(401, {
          code: '40112',
          message: '用户名或密码错误',
        }),
      ),
    );

    renderLogin();
    submit('admin', 'wrong-password');

    expect(await screen.findByText('用户名或密码错误。')).toBeInTheDocument();
    expect(localStorage.length).toBe(0);
  });

  it('登录成功跳转到 /dashboard', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        jsonResponse(200, {
          userId: 1,
          username: 'admin',
          role: 'ADMIN',
          csrfToken: 'csrf-123',
        }),
      ),
    );

    renderLogin();
    submit('admin', 'InitPass123456');

    await waitFor(() => {
      expect(screen.getByText('dashboard-page')).toBeInTheDocument();
    });
  });
});
