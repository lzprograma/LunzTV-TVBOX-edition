import { get, put } from "@vercel/blob";
import { createHash } from "node:crypto";

const WINDOW_MS = 15 * 60 * 1000;
const MAX_ATTEMPTS = 8;

function reply(res: any, status: number, payload: Record<string, unknown>) {
  res.setHeader("Cache-Control", "no-store, max-age=0");
  res.setHeader("Pragma", "no-cache");
  return res.status(status).json(payload);
}

function sha256(value: string): string {
  return createHash("sha256").update(value, "utf8").digest("hex");
}

async function consumeAttempt(ip: string): Promise<boolean> {
  const now = Date.now();
  const key = sha256(ip || "unknown-client");
  const pathname = `attempts/${key}.json`;
  const stored = await get(pathname, { access: "private" });
  let record: { startedAt?: number; count?: number } = {};

  if (stored) {
    try {
      record = await new Response(stored.stream).json() as { startedAt?: number; count?: number };
    } catch {
      record = {};
    }
  }

  const startedAt = Number(record.startedAt ?? 0);
  const currentCount = Number(record.count ?? 0);
  const inWindow = startedAt > 0 && now - startedAt < WINDOW_MS;
  if (inWindow && currentCount >= MAX_ATTEMPTS) return false;

  const next = {
    startedAt: inWindow ? startedAt : now,
    count: inWindow ? currentCount + 1 : 1,
    updatedAt: now,
  };
  await put(pathname, JSON.stringify(next), {
    access: "private",
    addRandomSuffix: false,
    allowOverwrite: true,
    contentType: "application/json",
  });
  return true;
}

export default async function handler(req: any, res: any) {
  if (req.method !== "POST") {
    return reply(res, 405, { valid: false, error: "method_not_allowed" });
  }

  const code = String(req.body?.code ?? "").trim();
  if (!/^[0-9]{6}$/.test(code)) return reply(res, 200, { valid: false });

  const forwarded = String(req.headers["x-forwarded-for"] ?? "");
  const ip = forwarded.split(",")[0]?.trim()
    || String(req.headers["x-real-ip"] ?? "unknown-client");

  try {
    if (!(await consumeAttempt(ip))) {
      res.setHeader("Retry-After", "900");
      return reply(res, 429, { valid: false, error: "too_many_attempts" });
    }

    const codeHash = sha256(code);
    const blob = await get(`licenses/${codeHash}.json`, { access: "private" });
    if (!blob) return reply(res, 200, { valid: false });

    const record = await new Response(blob.stream).json() as {
      codeHash?: string;
      signedToken?: string;
      expiresAt?: number;
      active?: boolean;
    };

    const valid = record.active === true
      && record.codeHash === codeHash
      && typeof record.signedToken === "string"
      && record.signedToken.startsWith("lunz-")
      && Number(record.expiresAt) > Date.now();

    if (!valid) return reply(res, 200, { valid: false });
    return reply(res, 200, { valid: true, token: record.signedToken });
  } catch {
    return reply(res, 503, { valid: false, error: "license_service_unavailable" });
  }
}
