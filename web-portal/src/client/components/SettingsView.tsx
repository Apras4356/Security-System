import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { BellRing, Check, Copy, KeyRound, Trash2, UserPlus, Users } from 'lucide-react';
import { api } from '../api.ts';
import { getDict, type Lang } from '../i18n.ts';
import type { AdminSettingsDTO, UserPublic, UserRole } from '../../shared/types.ts';

interface SettingsViewProps {
  lang: Lang;
  currentUser: UserPublic;
  runtime: string;
}

export function SettingsView({ lang, currentUser, runtime }: SettingsViewProps) {
  const t = getDict(lang);
  const [users, setUsers] = useState<UserPublic[]>([]);
  const [settings, setSettings] = useState<AdminSettingsDTO | null>(null);
  const [notice, setNotice] = useState<{ kind: 'ok' | 'error'; text: string } | null>(null);

  const [newUsername, setNewUsername] = useState('');
  const [newDisplay, setNewDisplay] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [newRole, setNewRole] = useState<UserRole>('member');

  const [botToken, setBotToken] = useState('');
  const [chatId, setChatId] = useState('');
  const [timeoutSec, setTimeoutSec] = useState(60);

  const [rotatedKey, setRotatedKey] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  const loadAll = useCallback(async () => {
    const [uRes, sRes] = await Promise.all([api.users(), api.adminSettings()]);
    setUsers(uRes.users);
    setSettings(sRes);
    setChatId(sRes.telegramChatId);
    setTimeoutSec(sRes.offlineTimeoutSec);
  }, []);

  useEffect(() => {
    void loadAll().catch((err) =>
      setNotice({ kind: 'error', text: err instanceof Error ? err.message : 'Failed to load settings' })
    );
  }, [loadAll]);

  const flash = (kind: 'ok' | 'error', text: string) => {
    setNotice({ kind, text });
    setTimeout(() => setNotice(null), 3500);
  };

  const handleAddUser = async (e: FormEvent) => {
    e.preventDefault();
    try {
      await api.createUser({
        username: newUsername.trim(),
        displayName: newDisplay.trim() || newUsername.trim(),
        password: newPassword,
        role: newRole,
      });
      setNewUsername('');
      setNewDisplay('');
      setNewPassword('');
      await loadAll();
      flash('ok', `Created account ${newUsername}`);
    } catch (err) {
      flash('error', err instanceof Error ? err.message : 'Failed to create user');
    }
  };

  const handleToggleActive = async (u: UserPublic) => {
    try {
      await api.updateUser(u.id, { isActive: !u.isActive });
      await loadAll();
    } catch (err) {
      flash('error', err instanceof Error ? err.message : 'Failed to update user');
    }
  };

  const handleResetPassword = async (u: UserPublic) => {
    const pw = window.prompt(`New password for ${u.username} (min 8 chars):`);
    if (!pw) return;
    try {
      await api.updateUser(u.id, { password: pw });
      flash('ok', `Updated password for ${u.username}`);
    } catch (err) {
      flash('error', err instanceof Error ? err.message : 'Failed to update password');
    }
  };

  const handleDeleteUser = async (u: UserPublic) => {
    if (!window.confirm(`Delete account "${u.username}"?`)) return;
    try {
      await api.deleteUser(u.id);
      await loadAll();
    } catch (err) {
      flash('error', err instanceof Error ? err.message : 'Failed to delete user');
    }
  };

  const handleSaveWatchdog = async (e: FormEvent) => {
    e.preventDefault();
    try {
      const updated = await api.saveAdminSettings({
        telegramBotToken: botToken.trim() || undefined,
        telegramChatId: chatId.trim(),
        offlineTimeoutSec: timeoutSec,
      });
      setSettings(updated);
      setBotToken('');
      flash('ok', t.settingsSaved);
    } catch (err) {
      flash('error', err instanceof Error ? err.message : 'Failed to save settings');
    }
  };

  const handleTestTelegram = async () => {
    try {
      await api.testTelegram();
      flash('ok', t.testAlertSent);
    } catch (err) {
      flash('error', err instanceof Error ? err.message : 'Telegram test failed');
    }
  };

  const handleRotateKey = async () => {
    if (!window.confirm(t.rotateKeyConfirm)) return;
    try {
      const res = await api.rotateDeviceKey();
      setRotatedKey(res.deviceKey);
      await loadAll();
    } catch (err) {
      flash('error', err instanceof Error ? err.message : 'Failed to rotate key');
    }
  };

  return (
    <div className="stack">
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
        <h2 className="page-heading">{t.settingsTitle}</h2>
        <span className="tag">{t.runtimeBadge}: {runtime}</span>
      </div>

      {notice && (
        <div className={`alert ${notice.kind === 'ok' ? 'alert-ok' : 'alert-error'}`}>
          {notice.text}
        </div>
      )}

      {/* Brain Pairing Key */}
      <section className="panel panel-pad stack">
        <div>
          <h3 className="panel-title"><KeyRound size={15} /> {t.pairingTitle}</h3>
          <p className="muted" style={{ margin: '0.3rem 0 0', fontSize: '0.84rem' }}>{t.pairingDesc}</p>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.75rem' }}>
          <div className="metric-tile" style={{ minWidth: 230 }}>
            <div className="metric-label">{t.currentKeyPreview}</div>
            <div className="metric-val mono">{settings?.deviceKeyPreview ?? '—'}</div>
          </div>
          <button type="button" className="btn" onClick={() => void handleRotateKey()}>
            <KeyRound size={14} />
            {t.rotateKeyBtn}
          </button>
        </div>
      </section>

      {/* Cloud Watchdog & Telegram */}
      <form className="panel panel-pad stack" onSubmit={handleSaveWatchdog}>
        <div>
          <h3 className="panel-title"><BellRing size={15} /> {t.watchdogTitle}</h3>
          <p className="muted" style={{ margin: '0.3rem 0 0', fontSize: '0.84rem' }}>{t.watchdogDesc}</p>
        </div>
        <div className="grid-3">
          <div className="field">
            <label>{t.botTokenLabel}</label>
            <input
              className="input"
              type="password"
              placeholder={settings?.telegramConfigured ? t.botTokenConfigured : '123456:ABC...'}
              value={botToken}
              onChange={(e) => setBotToken(e.target.value)}
            />
          </div>
          <div className="field">
            <label>{t.chatIdLabel}</label>
            <input
              className="input"
              type="text"
              placeholder="123456789"
              value={chatId}
              onChange={(e) => setChatId(e.target.value)}
            />
          </div>
          <div className="field">
            <label>{t.timeoutLabel}</label>
            <input
              className="input"
              type="number"
              min={20}
              max={600}
              value={timeoutSec}
              onChange={(e) => setTimeoutSec(Number(e.target.value))}
            />
          </div>
        </div>
        <div style={{ display: 'flex', gap: '0.55rem', flexWrap: 'wrap' }}>
          <button type="submit" className="btn btn-ink">{t.saveSettings}</button>
          <button type="button" className="btn" onClick={() => void handleTestTelegram()}>
            {t.sendTestAlert}
          </button>
        </div>
      </form>

      {/* Users Management */}
      <section className="panel">
        <div className="panel-header">
          <h3 className="panel-title"><Users size={15} /> {t.usersSectionTitle}</h3>
        </div>

        <div className="table-wrap" style={{ padding: '0 1.25rem' }}>
          <table className="table">
            <thead>
              <tr>
                <th>{t.username}</th>
                <th>{t.displayName}</th>
                <th>Role</th>
                <th>Status</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {users.map((u) => (
                <tr key={u.id}>
                  <td className="mono">{u.username}</td>
                  <td>{u.displayName}</td>
                  <td>
                    <span className={`tag ${u.role === 'admin' ? 'tag-ink' : ''}`}>
                      {u.role === 'admin' ? t.roleAdmin : t.roleMember}
                    </span>
                  </td>
                  <td>
                    <span className={`tag ${u.isActive ? 'tag-green' : 'tag-red'}`}>
                      {u.isActive ? 'Active' : 'Disabled'}
                    </span>
                  </td>
                  <td>
                    <div style={{ display: 'flex', gap: '0.35rem', justifyContent: 'flex-end' }}>
                      <button type="button" className="btn btn-sm" onClick={() => void handleResetPassword(u)}>
                        {t.resetPass}
                      </button>
                      {u.id !== currentUser.id && (
                        <>
                          <button type="button" className="btn btn-sm" onClick={() => void handleToggleActive(u)}>
                            {u.isActive ? t.disable : t.enable}
                          </button>
                          <button type="button" className="btn btn-sm btn-red-outline" onClick={() => void handleDeleteUser(u)} aria-label={t.btnDelete}>
                            <Trash2 size={13} />
                          </button>
                        </>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        <form
          onSubmit={handleAddUser}
          className="stack-sm"
          style={{ padding: '1rem 1.25rem', borderTop: '1px solid var(--border)', background: 'var(--surface-tinted)' }}
        >
          <strong style={{ fontSize: '0.84rem', display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
            <UserPlus size={14} /> {t.addUserTitle}
          </strong>
          <div className="grid-4">
            <input
              className="input"
              placeholder={t.username}
              value={newUsername}
              onChange={(e) => setNewUsername(e.target.value)}
              required
            />
            <input
              className="input"
              placeholder={t.displayName}
              value={newDisplay}
              onChange={(e) => setNewDisplay(e.target.value)}
            />
            <input
              className="input"
              type="password"
              minLength={8}
              placeholder={t.passwordHint}
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
              required
            />
            <select
              className="select"
              value={newRole}
              onChange={(e) => setNewRole(e.target.value as UserRole)}
            >
              <option value="member">{t.roleMember}</option>
              <option value="admin">{t.roleAdmin}</option>
            </select>
          </div>
          <div>
            <button type="submit" className="btn btn-ink btn-sm">{t.addUserBtn}</button>
          </div>
        </form>
      </section>

      {rotatedKey && (
        <div className="modal-backdrop" onClick={() => setRotatedKey(null)}>
          <div className="modal-card stack" onClick={(e) => e.stopPropagation()}>
            <h3 style={{ margin: 0, fontSize: '1.05rem' }}>{t.keyReadyTitle}</h3>
            <p className="muted" style={{ margin: 0, fontSize: '0.85rem' }}>{t.keyReadyDesc}</p>
            <div className="key-box">{rotatedKey}</div>
            <div style={{ display: 'flex', gap: '0.5rem', justifyContent: 'flex-end' }}>
              <button
                type="button"
                className="btn"
                onClick={async () => {
                  await navigator.clipboard.writeText(rotatedKey).catch(() => {});
                  setCopied(true);
                  setTimeout(() => setCopied(false), 2000);
                }}
              >
                {copied ? <Check size={14} /> : <Copy size={14} />}
                {copied ? t.copied : t.copyKey}
              </button>
              <button type="button" className="btn btn-ink" onClick={() => setRotatedKey(null)}>
                Done
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
