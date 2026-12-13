import { list, put } from "@vercel/blob";

function reply(res: any, status: number, payload: Record<string, unknown>) {
  res.setHeader("Cache-Control", "no-store");
  return res.status(status).json(payload);
}

export default async function handler(req: any, res: any) {
  if (req.method !== "POST") return reply(res, 405, { ok: false, error: "method_not_allowed" });

  const expected = process.env.LUNZTV_ADMIN_KEY;
  const supplied = req.headers["x-lunztv-admin-key"];
  if (!expected || supplied !== expected) return reply(res, 401, { ok: false, error: "unauthorized" });

  const code = String(req.body?.code ?? "").trim().toUpperCase();
  if (!/^[A-Z0-9]{6}$/.test(code)) return reply(res, 400, { ok: false, error: "code_must_be_six_alphanumeric_characters" });

  const pathname = `licenses/${code}.json`;
  try {
    const existing = await list({ prefix: pathname, limit: 1 });
    if (existing.blobs.some((blob) => blob.pathname === pathname)) {
      return reply(res, 409, { ok: false, error: "code_already_issued" });
    }

    await put(
      pathname,
      JSON.stringify({ code, active: true, createdAt: new Date().toISOString() }),
      { access: "private", addRandomSuffix: false, allowOverwrite: false, contentType: "application/json" },
    );
    return reply(res, 201, { ok: true, code });
  } catch (error) {
    const message = error instanceof Error ? error.message : "storage_error";
    return reply(res, 500, { ok: false, error: "storage_error", detail: message.slice(0, 160) });
  }
}
