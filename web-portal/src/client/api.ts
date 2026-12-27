import type {
  AdminSettingsDTO,
  AlarmSoundMeta,
  CommandType,
  EventLogDTO,
  SystemStatusResponse,
  UserPublic,
  UserRole,
} from '../shared/types.ts';

async function apiFetch<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    credentials: 'include',
    ...init,
    headers: {
      ...(init?.body instanceof Uint8Array || typeof init?.body === 'string'
        ? {}
        : { 'Content-Type': 'application/json' }),
      ...(init?.headers ?? {}),
    },
  });
  if (!res.ok) {
    const errBody = await res.json().catch(() => ({ error: `HTTP ${res.status}` }));
    throw new Error(errBody.error || `HTTP ${res.status}`);
  }
  return res.json() as Promise<T>;
}

export const api = {
  setupStatus: () =>
    apiFetch<{ setupRequired: boolean; runtime: string }>('/api/auth/setup-status'),

  setup: (payload: { username: string; displayName: string; password: string }) =>
    apiFetch<{ user: UserPublic; deviceKey: string | null }>('/api/auth/setup', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    }),

  login: (payload: { username: string; password: string }) =>
    apiFetch<{ user: UserPublic }>('/api/auth/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    }),

  logout: () =>
    apiFetch<{ ok: boolean }>('/api/auth/logout', { method: 'POST' }),

  me: () => apiFetch<{ user: UserPublic }>('/api/auth/me'),

  status: () => apiFetch<SystemStatusResponse>('/api/status'),

  sendCommand: (type: CommandType, payload?: Record<string, unknown>) =>
    apiFetch<{ ok: boolean; id: string }>('/api/commands', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ type, payload }),
    }),

  logs: (params?: { severity?: string; limit?: number }) => {
    const q = new URLSearchParams();
    if (params?.severity) q.set('severity', params.severity);
    if (params?.limit) q.set('limit', String(params.limit));
    return apiFetch<{ logs: EventLogDTO[] }>(`/api/logs?${q.toString()}`);
  },

  sounds: () =>
    apiFetch<{
      sounds: AlarmSoundMeta[];
      activeSoundId: string;
      mouthSyncStatus: string;
      mouthSyncedSoundId: string;
    }>('/api/sounds'),

  uploadSound: (name: string, audioBase64: string) =>
    apiFetch<{ sound: AlarmSoundMeta }>('/api/sounds', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name, audioBase64 }),
    }),

  selectSound: (id: string) =>
    apiFetch<{ ok: boolean; activeSound: AlarmSoundMeta }>(`/api/sounds/${encodeURIComponent(id)}/select`, {
      method: 'POST',
    }),

  deleteSound: (id: string) =>
    apiFetch<{ ok: boolean; fallbackSoundId: string | null }>(`/api/sounds/${encodeURIComponent(id)}`, {
      method: 'DELETE',
    }),

  users: () => apiFetch<{ users: UserPublic[] }>('/api/users'),

  createUser: (payload: { username: string; displayName: string; password: string; role: UserRole }) =>
    apiFetch<{ user: UserPublic }>('/api/users', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    }),

  updateUser: (id: string, payload: { displayName?: string; role?: UserRole; isActive?: boolean; password?: string }) =>
    apiFetch<{ user: UserPublic }>(`/api/users/${encodeURIComponent(id)}`, {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    }),

  deleteUser: (id: string) =>
    apiFetch<{ ok: boolean }>(`/api/users/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  adminSettings: () => apiFetch<AdminSettingsDTO>('/api/admin/settings'),

  saveAdminSettings: (payload: {
    telegramBotToken?: string;
    clearTelegramToken?: boolean;
    telegramChatId?: string;
    offlineTimeoutSec?: number;
  }) =>
    apiFetch<AdminSettingsDTO>('/api/admin/settings', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    }),

  rotateDeviceKey: () =>
    apiFetch<{ deviceKey: string; deviceKeyPreview: string }>('/api/admin/rotate-device-key', {
      method: 'POST',
    }),

  testTelegram: () =>
    apiFetch<{ ok: boolean }>('/api/admin/test-telegram', { method: 'POST' }),
};
