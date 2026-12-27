import type { DbAdapter, SqlParam } from './adapter.js';

function bindParams(stmt: D1PreparedStatement, params: SqlParam[] = []): D1PreparedStatement {
  if (params.length === 0) return stmt;
  const converted = params.map((p) => {
    if (p instanceof Uint8Array) {
      return p.buffer.slice(p.byteOffset, p.byteOffset + p.byteLength);
    }
    return p;
  });
  return stmt.bind(...converted);
}

export class D1Adapter implements DbAdapter {
  readonly runtime = 'cloudflare-workers' as const;
  constructor(private readonly d1: D1Database) {}

  async all<T = Record<string, unknown>>(sql: string, params: SqlParam[] = []): Promise<T[]> {
    const res = await bindParams(this.d1.prepare(sql), params).all<T>();
    return res.results ?? [];
  }

  async get<T = Record<string, unknown>>(sql: string, params: SqlParam[] = []): Promise<T | null> {
    const row = await bindParams(this.d1.prepare(sql), params).first<T>();
    return row ?? null;
  }

  async run(sql: string, params: SqlParam[] = []): Promise<{ changes: number }> {
    const res = await bindParams(this.d1.prepare(sql), params).run();
    return { changes: res.meta?.changes ?? 0 };
  }

  async exec(sql: string): Promise<void> {
    await this.d1.prepare(sql).run();
  }
}
