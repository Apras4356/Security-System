import { appendLog, getConfigValue, type DbAdapter } from '../db/adapter.js';
import { sendTelegramAlert, type FetchLike } from './telegram.js';

export interface WatchdogResult {
  checkedAt: number;
  triggered: boolean;
  telegramSent: boolean;
  reason?: string;
}

export async function checkArmedBrainOffline(
  db: DbAdapter,
  options: { now?: number; fetchFn?: FetchLike } = {}
): Promise<WatchdogResult> {
  const now = options.now ?? Date.now();
  const state = await db.get<{
    armed: number;
    last_heartbeat_at: number;
    offline_alert_sent: number;
    jamming_detected: number;
  }>(
    `SELECT armed, last_heartbeat_at, offline_alert_sent, jamming_detected FROM device_state WHERE id = 1`
  );

  if (!state || !state.armed || state.last_heartbeat_at <= 0) {
    return { checkedAt: now, triggered: false, telegramSent: false };
  }

  const timeoutSecRaw = await getConfigValue(db, 'offline_timeout_sec');
  const timeoutSec = Math.max(20, Math.min(600, Number(timeoutSecRaw) || 60));
  const silentMs = now - state.last_heartbeat_at;

  if (silentMs <= timeoutSec * 1000 || state.offline_alert_sent === 1) {
    return { checkedAt: now, triggered: false, telegramSent: false };
  }

  const silentSec = Math.round(silentMs / 1000);
  const details = `Armed Brain lost cloud heartbeat for ${silentSec}s (threshold ${timeoutSec}s). Possible Wi-Fi jamming or power cut!`;

  await db.run(`UPDATE device_state SET offline_alert_sent = 1 WHERE id = 1`);
  await appendLog(db, 'critical', 'cloud_watchdog', 'BRAIN OFFLINE (ARMED)', details, 'watchdog', now);

  const botToken = await getConfigValue(db, 'telegram_bot_token');
  const chatId = await getConfigValue(db, 'telegram_chat_id');

  let telegramSent = false;
  if (botToken && chatId) {
    const msg =
      `🚨 *CRITICAL: ARMED BRAIN OFFLINE*\n` +
      `No heartbeat for *${silentSec}s* (limit ${timeoutSec}s).\n` +
      `Possible *Wi-Fi Jamming*, internet cut, or power loss!\n` +
      `Check your V2 portal immediately.`;
    const tgRes = await sendTelegramAlert(botToken, chatId, msg, options.fetchFn);
    telegramSent = tgRes.ok;
    if (!tgRes.ok) {
      await appendLog(db, 'warn', 'cloud_watchdog', 'Telegram watchdog alert failed', tgRes.error ?? 'Unknown', 'watchdog', now);
    }
  }

  return { checkedAt: now, triggered: true, telegramSent, reason: details };
}
