import { useCallback, useEffect, useState } from 'react';
import { LogOut, Moon, Shield, Sun } from 'lucide-react';
import { api } from './api.ts';
import { getDict, type Lang } from './i18n.ts';
import type { UserPublic } from '../shared/types.ts';
import { AuthView } from './components/AuthView.tsx';
import { DashboardView } from './components/DashboardView.tsx';
import { SoundStudioView } from './components/SoundStudioView.tsx';
import { LogsView } from './components/LogsView.tsx';
import { SettingsView } from './components/SettingsView.tsx';

type Tab = 'dashboard' | 'sounds' | 'logs' | 'settings';
type Theme = 'light' | 'dark';

export function App() {
  const [lang, setLang] = useState<Lang>(() => {
    const saved = localStorage.getItem('secsys_v2_lang');
    return saved === 'el' ? 'el' : 'en';
  });
  const [theme, setTheme] = useState<Theme>(() => {
    const saved = localStorage.getItem('secsys_v2_theme');
    return saved === 'dark' ? 'dark' : 'light';
  });
  const [loading, setLoading] = useState(true);
  const [setupRequired, setSetupRequired] = useState(false);
  const [user, setUser] = useState<UserPublic | null>(null);
  const [tab, setTab] = useState<Tab>('dashboard');
  const [runtime, setRuntime] = useState<string>('node-sqlite');

  const t = getDict(lang);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    localStorage.setItem('secsys_v2_theme', theme);
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) {
      meta.setAttribute('content', theme === 'dark' ? '#111110' : '#f7f6f2');
    }
  }, [theme]);

  const toggleTheme = () => {
    setTheme((prev) => (prev === 'dark' ? 'light' : 'dark'));
  };

  const toggleLang = () => {
    const next: Lang = lang === 'en' ? 'el' : 'en';
    setLang(next);
    localStorage.setItem('secsys_v2_lang', next);
  };

  const bootstrap = useCallback(async () => {
    setLoading(true);
    try {
      const setup = await api.setupStatus();
      setSetupRequired(setup.setupRequired);
      setRuntime(setup.runtime);
      if (!setup.setupRequired) {
        try {
          const me = await api.me();
          setUser(me.user);
        } catch {
          setUser(null);
        }
      }
    } catch {
      setUser(null);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void bootstrap();
  }, [bootstrap]);

  const handleLogout = async () => {
    await api.logout().catch(() => {});
    setUser(null);
    setTab('dashboard');
  };

  if (loading) {
    return (
      <div className="auth-wrapper">
        <div className="muted">{t.appName}...</div>
      </div>
    );
  }

  if (!user) {
    return (
      <AuthView
        setupRequired={setupRequired}
        lang={lang}
        theme={theme}
        onToggleLang={toggleLang}
        onToggleTheme={toggleTheme}
        onAuthenticated={(u) => {
          setSetupRequired(false);
          setUser(u);
        }}
      />
    );
  }

  const isAdmin = user.role === 'admin';
  const navItems: Array<{ id: Tab; label: string }> = [
    { id: 'dashboard', label: t.navDashboard },
    { id: 'sounds', label: t.navSounds },
    { id: 'logs', label: t.navLogs },
    ...(isAdmin ? [{ id: 'settings' as Tab, label: t.navSettings }] : []),
  ];

  return (
    <div className="app-shell">
      <header className="editorial-header">
        <div className="editorial-header-inner">
          <div className="brand">
            <div className="brand-mark">
              <Shield size={16} strokeWidth={2.2} />
            </div>
            <div>
              <h1 className="brand-title">{t.appName}</h1>
              <span className="brand-sub">{t.appSubtitle}</span>
            </div>
          </div>

          <nav className="nav-inline" role="tablist" aria-label="Main navigation">
            {navItems.map((item) => (
              <button
                key={item.id}
                type="button"
                role="tab"
                aria-selected={tab === item.id}
                className={`nav-link ${tab === item.id ? 'active' : ''}`}
                onClick={() => setTab(item.id)}
              >
                {item.label}
              </button>
            ))}
          </nav>

          <div className="header-actions">
            <span className="user-tag">
              {user.displayName} · {isAdmin ? t.roleAdmin : t.roleMember}
            </span>
            <button
              type="button"
              className="icon-btn"
              onClick={toggleTheme}
              title={theme === 'dark' ? t.themeLight : t.themeDark}
              aria-label={theme === 'dark' ? t.themeLight : t.themeDark}
            >
              {theme === 'dark' ? <Sun size={15} /> : <Moon size={15} />}
            </button>
            <button type="button" className="lang-btn" onClick={toggleLang}>
              {lang === 'en' ? 'EL' : 'EN'}
            </button>
            <button type="button" className="icon-btn" onClick={handleLogout} title={t.logout} aria-label={t.logout}>
              <LogOut size={15} />
            </button>
          </div>
        </div>

        <nav className="mobile-nav-strip" aria-label="Mobile navigation">
          {navItems.map((item) => (
            <button
              key={item.id}
              type="button"
              className={`nav-link ${tab === item.id ? 'active' : ''}`}
              onClick={() => setTab(item.id)}
            >
              {item.label}
            </button>
          ))}
        </nav>
      </header>

      <main className="main-container">
        {tab === 'dashboard' && (
          <DashboardView
            lang={lang}
            user={user}
            onOpenLogs={() => setTab('logs')}
            onOpenSounds={() => setTab('sounds')}
          />
        )}
        {tab === 'sounds' && <SoundStudioView lang={lang} user={user} theme={theme} />}
        {tab === 'logs' && <LogsView lang={lang} />}
        {tab === 'settings' && isAdmin && (
          <SettingsView lang={lang} currentUser={user} runtime={runtime} />
        )}
      </main>
    </div>
  );
}
