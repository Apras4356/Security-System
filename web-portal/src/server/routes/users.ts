import { Hono } from 'hono';
import { appendLog } from '../db/adapter.js';
import { hashPassword, randomId } from '../services/crypto.js';
import { isAdmin, toUserPublic, type AppBindings, type UserRow } from '../context.js';
import type { UserRole } from '../../shared/types.js';

export const userRoutes = new Hono<AppBindings>();

userRoutes.use('*', async (c, next) => {
  const user = c.get('user');
  if (!user) return c.json({ error: 'Unauthorized' }, 401);
  if (!isAdmin(user)) return c.json({ error: 'Admin access required.' }, 403);
  await next();
});

userRoutes.get('/', async (c) => {
  const db = c.get('db');
  const rows = await db.all<UserRow>(`SELECT * FROM users ORDER BY created_at ASC`);
  return c.json({ users: rows.map(toUserPublic) });
});

userRoutes.post('/', async (c) => {
  const db = c.get('db');
  const actor = c.get('user')!;
  const body = await c.req.json<{
    username?: string;
    displayName?: string;
    password?: string;
    role?: UserRole;
  }>().catch(() => null);

  const username = (body?.username ?? '').trim().toLowerCase();
  const displayName = (body?.displayName ?? '').trim() || username;
  const password = body?.password ?? '';
  const role: UserRole = body?.role === 'admin' ? 'admin' : 'member';

  if (!/^[a-z0-9._-]{3,32}$/.test(username)) {
    return c.json({ error: 'Username must be 3-32 characters (letters, numbers, ._-).' }, 400);
  }
  if (password.length < 8) {
    return c.json({ error: 'Password must be at least 8 characters.' }, 400);
  }

  const dup = await db.get<{ id: string }>(`SELECT id FROM users WHERE username = ?`, [username]);
  if (dup) {
    return c.json({ error: 'Username already exists.' }, 409);
  }

  const id = randomId('usr');
  const hash = await hashPassword(password);
  const now = Date.now();
  await db.run(
    `INSERT INTO users (id, username, display_name, password_hash, role, is_active, created_at)
     VALUES (?, ?, ?, ?, ?, 1, ?)`,
    [id, username, displayName, hash, role, now]
  );

  await appendLog(db, 'info', 'auth', 'User created', `Created ${role} account "${username}"`, actor.username, now);
  const created = await db.get<UserRow>(`SELECT * FROM users WHERE id = ?`, [id]);
  return c.json({ user: created ? toUserPublic(created) : null }, 201);
});

userRoutes.patch('/:id', async (c) => {
  const db = c.get('db');
  const actor = c.get('user')!;
  const targetId = c.req.param('id');

  const target = await db.get<UserRow>(`SELECT * FROM users WHERE id = ?`, [targetId]);
  if (!target) return c.json({ error: 'User not found.' }, 404);

  const body = await c.req.json<{
    displayName?: string;
    role?: UserRole;
    isActive?: boolean;
    password?: string;
  }>().catch(() => null);

  if (!body) return c.json({ error: 'Invalid JSON body.' }, 400);

  const nextRole: UserRole =
    body.role === 'admin' || body.role === 'member' ? body.role : target.role;
  const nextActive = typeof body.isActive === 'boolean' ? (body.isActive ? 1 : 0) : target.is_active;
  const nextDisplayName =
    typeof body.displayName === 'string' && body.displayName.trim()
      ? body.displayName.trim()
      : target.display_name;

  if (target.id === actor.id && (nextActive === 0 || nextRole !== 'admin')) {
    return c.json({ error: 'You cannot disable or demote your own admin account.' }, 400);
  }

  // Protect last active admin
  if (target.role === 'admin' && (nextRole !== 'admin' || nextActive === 0)) {
    const adminCnt = await db.get<{ cnt: number }>(
      `SELECT COUNT(*) AS cnt FROM users WHERE role = 'admin' AND is_active = 1`
    );
    if ((adminCnt?.cnt ?? 0) <= 1) {
      return c.json({ error: 'Cannot remove or disable the last active admin.' }, 400);
    }
  }

  if (typeof body.password === 'string' && body.password.length > 0) {
    if (body.password.length < 8) {
      return c.json({ error: 'Password must be at least 8 characters.' }, 400);
    }
    const newHash = await hashPassword(body.password);
    await db.run(
      `UPDATE users SET display_name = ?, role = ?, is_active = ?, password_hash = ? WHERE id = ?`,
      [nextDisplayName, nextRole, nextActive, newHash, targetId]
    );
  } else {
    await db.run(
      `UPDATE users SET display_name = ?, role = ?, is_active = ? WHERE id = ?`,
      [nextDisplayName, nextRole, nextActive, targetId]
    );
  }

  if (nextActive === 0) {
    await db.run(`DELETE FROM sessions WHERE user_id = ?`, [targetId]);
  }

  await appendLog(db, 'info', 'auth', 'User updated', `Updated "${target.username}" (role=${nextRole}, active=${nextActive === 1})`, actor.username);
  const updated = await db.get<UserRow>(`SELECT * FROM users WHERE id = ?`, [targetId]);
  return c.json({ user: updated ? toUserPublic(updated) : null });
});

userRoutes.delete('/:id', async (c) => {
  const db = c.get('db');
  const actor = c.get('user')!;
  const targetId = c.req.param('id');

  if (targetId === actor.id) {
    return c.json({ error: 'You cannot delete your own account.' }, 400);
  }

  const target = await db.get<UserRow>(`SELECT * FROM users WHERE id = ?`, [targetId]);
  if (!target) return c.json({ error: 'User not found.' }, 404);

  if (target.role === 'admin') {
    const adminCnt = await db.get<{ cnt: number }>(
      `SELECT COUNT(*) AS cnt FROM users WHERE role = 'admin' AND is_active = 1`
    );
    if ((adminCnt?.cnt ?? 0) <= 1) {
      return c.json({ error: 'Cannot delete the last active admin.' }, 400);
    }
  }

  await db.run(`DELETE FROM users WHERE id = ?`, [targetId]);
  await appendLog(db, 'info', 'auth', 'User deleted', `Deleted account "${target.username}"`, actor.username);
  return c.json({ ok: true });
});
