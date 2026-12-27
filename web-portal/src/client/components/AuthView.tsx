import { useState, type FormEvent } from 'react';
import { Check, Copy, KeyRound, Moon, Shield, Sun } from 'lucide-react';
import { api } from '../api.ts';
import { getDict, type Lang } from '../i18n.ts';
import type { UserPublic } from '../../shared/types.ts';

interface AuthViewProps {
  setupRequired: boolean;
  lang: Lang;
  theme: 'light' | 'dark';
  onToggleLang: () => void;
  onToggleTheme: () => void;
  onAuthenticated: (user: UserPublic) => void;
}

export function AuthView({
  setupRequired,
  lang,
  theme,
  onToggleLang,
  onToggleTheme,
  onAuthenticated,
}: AuthViewProps) {
  const t = getDict(lang);
  const [username, setUsername] = useState(setupRequired ? 'admin' : '');
  const [displayName, setDisplayName] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const [generatedKey, setGeneratedKey] = useState<string | null>(null);
  const [pendingUser, setPendingUser] = useState<UserPublic | null>(null);
  const [copied, setCopied] = useState(false);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      if (setupRequired) {
        const res = await api.setup({
          username: username.trim(),
          displayName: displayName.trim() || username.trim(),
          password,
        });
        if (res.deviceKey) {
          setGeneratedKey(res.deviceKey);
          setPendingUser(res.user);
        } else {
          onAuthenticated(res.user);
        }
      } else {
        const res = await api.login({ username: username.trim(), password });
        onAuthenticated(res.user);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Authentication failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleCopy = async () => {
    if (!generatedKey) return;
    await navigator.clipboard.writeText(generatedKey).catch(() => {});
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  if (generatedKey && pendingUser) {
    return (
      <div className="auth-wrapper">
        <div className="auth-card stack">
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <div className="brand-mark"><KeyRound size={16} /></div>
            <div style={{ display: 'flex', gap: '0.45rem', alignItems: 'center' }}>
              <button
                type="button"
                className="icon-btn"
                onClick={onToggleTheme}
                title={theme === 'dark' ? t.themeLight : t.themeDark}
                aria-label={theme === 'dark' ? t.themeLight : t.themeDark}
              >
                {theme === 'dark' ? <Sun size={15} /> : <Moon size={15} />}
              </button>
              <button type="button" className="lang-btn" onClick={onToggleLang}>
                {lang === 'en' ? 'EL' : 'EN'}
              </button>
            </div>
          </div>
          <div>
            <h2 style={{ margin: '0 0 0.4rem', fontSize: '1.2rem' }}>{t.keyReadyTitle}</h2>
            <p className="muted" style={{ margin: 0, fontSize: '0.86rem', lineHeight: 1.5 }}>
              {t.keyReadyDesc}
            </p>
          </div>
          <div className="key-box">{generatedKey}</div>
          <button type="button" className="btn" onClick={handleCopy}>
            {copied ? <Check size={15} /> : <Copy size={15} />}
            {copied ? t.copied : t.copyKey}
          </button>
          <button type="button" className="btn btn-green" onClick={() => onAuthenticated(pendingUser)}>
            {t.enterDashboard}
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="auth-wrapper">
      <form className="auth-card stack" onSubmit={handleSubmit}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div className="brand">
            <div className="brand-mark"><Shield size={16} strokeWidth={2.2} /></div>
            <div>
              <h1 className="brand-title">{t.appName}</h1>
              <span className="brand-sub">{t.appSubtitle}</span>
            </div>
          </div>
          <div style={{ display: 'flex', gap: '0.45rem', alignItems: 'center' }}>
            <button
              type="button"
              className="icon-btn"
              onClick={onToggleTheme}
              title={theme === 'dark' ? t.themeLight : t.themeDark}
              aria-label={theme === 'dark' ? t.themeLight : t.themeDark}
            >
              {theme === 'dark' ? <Sun size={15} /> : <Moon size={15} />}
            </button>
            <button type="button" className="lang-btn" onClick={onToggleLang}>
              {lang === 'en' ? 'EL' : 'EN'}
            </button>
          </div>
        </div>

        <div style={{ borderTop: '1px solid var(--border)', paddingTop: '1rem' }}>
          <h2 style={{ margin: '0 0 0.3rem', fontSize: '1.15rem', letterSpacing: '-0.015em' }}>
            {setupRequired ? t.setupTitle : t.loginTitle}
          </h2>
          <p className="muted" style={{ margin: 0, fontSize: '0.85rem', lineHeight: 1.45 }}>
            {setupRequired ? t.setupDesc : t.loginDesc}
          </p>
        </div>

        {error && <div className="alert alert-error">{error}</div>}

        <div className="field">
          <label htmlFor="auth-user">{t.username}</label>
          <input
            id="auth-user"
            className="input"
            type="text"
            autoComplete="username"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            required
          />
        </div>

        {setupRequired && (
          <div className="field">
            <label htmlFor="auth-display">{t.displayName}</label>
            <input
              id="auth-display"
              className="input"
              type="text"
              placeholder="Home Admin"
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
            />
          </div>
        )}

        <div className="field">
          <label htmlFor="auth-pass">{t.password}</label>
          <input
            id="auth-pass"
            className="input"
            type="password"
            autoComplete={setupRequired ? 'new-password' : 'current-password'}
            placeholder={setupRequired ? t.passwordHint : ''}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
            minLength={setupRequired ? 8 : 1}
          />
        </div>

        <button type="submit" className="btn btn-ink" disabled={busy}>
          {setupRequired ? t.createAdminBtn : t.loginBtn}
        </button>
      </form>
    </div>
  );
}
