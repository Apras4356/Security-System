import { Hono } from 'hono';
import { appendLog, getConfigValue, setConfigValue } from '../db/adapter.js';
import { randomHex, sha256Hex } from '../services/crypto.js';
import { sendTelegramAlert } from '../services/telegram.js';
import { isAdmin, type AppBindings } from '../context.js';
import type { AdminSettingsDTO } from '../../shared/types.js';

export const adminRoutes = new Hono<AppBindings>();

adminRoutes.use('*', async (c, next) => {
  const user = c.get('user');
  if (!user) return c.json({ error: 'Unauthorized' }, 401);
  if (!isAdmin(user)) return c.json({ error: 'Admin access required.' }, 403);
  await next();
});

adminRoutes.get('/settings', async (c) => {
  const db = c.get('db');
  const token = await getConfigValue(db, 'telegram_bot_token');
  const chatId = (await getConfigValue(db, 'telegram_chat_id')) ?? '';
  const timeoutRaw = await getConfigValue(db, 'offline_timeout_sec');
  const keyPreview = (await getConfigValue(db, 'device_key_preview')) ?? 'Not generated';

  const dto: AdminSettingsDTO = {
    telegramConfigured: Boolean(token && token.length > 0),
    telegramChatId: chatId,
    offlineTimeoutSec: Math.max(20, Math.min(600, Number(timeoutRaw) || 60)),
    deviceKeyPreview: keyPreview,
    runtime: db.runtime,
  };
  return c.json(dto);
});

adminRoutes.put('/settings', async (c) => {
  const db = c.get('db');
  const actor = c.get('user')!;
  const body = await c.req.json<{
    telegramBotToken?: string;
    clearTelegramToken?: boolean;
    telegramChatId?: string;
    offlineTimeoutSec?: number;
  }>().catch(() => null);

  if (!body) return c.json({ error: 'Invalid JSON body.' }, 400);

  if (body.clearTelegramToken) {
    await setConfigValue(db, 'telegram_bot_token', '');
  } else if (typeof body.telegramBotToken === 'string' && body.telegramBotToken.trim() && !body.telegramBotToken.includes('••')) {
    await setConfigValue(db, 'telegram_bot_token', body.telegramBotToken.trim());
  }

  if (typeof body.telegramChatId === 'string') {
    await setConfigValue(db, 'telegram_chat_id', body.telegramChatId.trim());
  }

  if (typeof body.offlineTimeoutSec === 'number' && Number.isFinite(body.offlineTimeoutSec)) {
    const clamped = Math.max(20, Math.min(600, Math.round(body.offlineTimeoutSec)));
    await setConfigValue(db, 'offline_timeout_sec', String(clamped));
  }

  await appendLog(db, 'info', 'user', 'Cloud watchdog settings updated', 'Updated Telegram / offline timeout settings.', actor.username);

  const token = await getConfigValue(db, 'telegram_bot_token');
  const chatId = (await getConfigValue(db, 'telegram_chat_id')) ?? '';
  const timeoutRaw = await getConfigValue(db, 'offline_timeout_sec');
  const keyPreview = (await getConfigValue(db, 'device_key_preview')) ?? 'Not generated';

  return c.json({
    telegramConfigured: Boolean(token && token.length > 0),
    telegramChatId: chatId,
    offlineTimeoutSec: Math.max(20, Math.min(600, Number(timeoutRaw) || 60)),
    deviceKeyPreview: keyPreview,
    runtime: db.runtime,
  } satisfies AdminSettingsDTO);
});

adminRoutes.post('/rotate-device-key', async (c) => {
  const db = c.get('db');
  const actor = c.get('user')!;
  const newKey = `secv2_${randomHex(24)}`;
  const preview = `${newKey.slice(0, 10)}…${newKey.slice(-4)}`;

  await setConfigValue(db, 'device_key_hash', await sha256Hex(newKey));
  await setConfigValue(db, 'device_key_preview', preview);
  await appendLog(db, 'warn', 'auth', 'Device API key rotated', `New key preview: ${preview}`, actor.username);

  return c.json({ deviceKey: newKey, deviceKeyPreview: preview });
});

adminRoutes.post('/test-telegram', async (c) => {
  const db = c.get('db');
  const token = await getConfigValue(db, 'telegram_bot_token');
  const chatId = await getConfigValue(db, 'telegram_chat_id');
  if (!token || !chatId) {
    return c.json({ error: 'Configure Telegram Bot Token and Chat ID first.' }, 400);
  }
  const res = await sendTelegramAlert(
    token,
    chatId,
    '✅ *Security System V2 Watchdog Test*\nCloud offline alerts (dead-man\'s switch) are configured and working!',
    c.get('fetchFn')
  );
  if (!res.ok) {
    return c.json({ error: res.error ?? 'Telegram request failed.' }, 502);
  }
  return c.json({ ok: true });
});
