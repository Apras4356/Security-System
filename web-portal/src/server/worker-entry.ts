import { createApp } from './app.js';
import { bootstrapDatabase } from './db/adapter.js';
import { D1Adapter } from './db/d1-adapter.js';
import { checkArmedBrainOffline } from './services/watchdog.js';

export interface Env {
  DB: D1Database;
  ASSETS: Fetcher;
}

const bootstrappedDatabases = new WeakSet<D1Database>();

async function ensureDb(env: Env): Promise<D1Adapter> {
  const adapter = new D1Adapter(env.DB);
  if (!bootstrappedDatabases.has(env.DB)) {
    await bootstrapDatabase(adapter);
    bootstrappedDatabases.add(env.DB);
  }
  return adapter;
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname.startsWith('/api/')) {
      const app = createApp({
        getDb: () => ensureDb(env),
      });
      return app.fetch(request, env, ctx);
    }
    return env.ASSETS.fetch(request);
  },

  async scheduled(_controller: ScheduledController, env: Env, ctx: ExecutionContext): Promise<void> {
    ctx.waitUntil(
      (async () => {
        const db = await ensureDb(env);
        await checkArmedBrainOffline(db);
      })()
    );
  },
} satisfies ExportedHandler<Env>;
