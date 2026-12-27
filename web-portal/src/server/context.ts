import type { DbAdapter } from './db/adapter.js';
import type { UserPublic, UserRole } from '../shared/types.js';
import type { FetchLike } from './services/telegram.js';

export interface AppBindings {
  Variables: {
    db: DbAdapter;
    user: UserPublic | null;
    sessionTokenHash: string | null;
    fetchFn: FetchLike;
    secureCookies: boolean;
  };
}

export interface UserRow {
  id: string;
  username: string;
  display_name: string;
  password_hash: string;
  role: UserRole;
  is_active: number;
  created_at: number;
  last_login_at: number | null;
}

export function toUserPublic(row: UserRow): UserPublic {
  return {
    id: row.id,
    username: row.username,
    displayName: row.display_name,
    role: row.role,
    isActive: row.is_active === 1,
    createdAt: row.created_at,
    lastLoginAt: row.last_login_at,
  };
}

export function isAdmin(user: UserPublic | null): boolean {
  return user !== null && user.role === 'admin' && user.isActive;
}
