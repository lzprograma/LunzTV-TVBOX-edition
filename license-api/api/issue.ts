import { list, put } from "@vercel/blob";

function reply(res: any, status: number, payload: Record<string, unknown>) {
  res.setHeader("Cache-Control", "no-store, max-age=0");
  res.setHeader("Pragma", "no-cache");
  return res.status(status).json(payload);
}

export default async function handler(req: any, res: any) {
  if (req.method !== "POST") {
    return reply(res, 405, { ok: false, error: "method_not_allowed" });
  }

  const expected = process.env.LUNZTV_ADMIN_KEY;
  const supplied = req.headers["x-lunztv-admin-key"];
  if (!expected || supplied !== expected) {
    return reply(res, 401, { ok: false, error: "unauthorized" });
  }

  const codeHash = String(req.body?.codeHash ?? "").trim().toLowerCase();
  const signedToken = String(req.body?.signedToken ?? "").trim();
  const expiresAt = Number(req.body?.expiresAt);

  if (!/^[a-f0-9]{64}$/.test(codeHash)) {
    return reply(res, 400, { ok: false, error: "invalid_code_hash" });
  }
  if (!signedToken.startsWith("lunz-") || signedToken.length > 4096) {
    return reply(res, 400, { ok: false, error: "invalid_signed_entitlement" });
  }
  if (!Number.isSafeInteger(expiresAt) || expiresAt <= Date.now()) {
    return reply(res, 400, { ok: false, error: "invalid_expiration" });
  }

  const pathname = `licenses/${codeHash}.json`;
  try {
    const existing = await list({ prefix: pathname, limit: 1 });
    if (existing.blobs.some((blob) => blob.pathname === pathname)) {
      return reply(res, 409, { ok: false, error: "code_already_issued" });
    }

    // The raw six-digit code is never written to storage. Only its SHA-256 digest is used
    // as the record key; the entitlement itself remains signed by the Termux ECDSA key.
    await put(
      pathname,
      JSON.stringify({
        codeHash,
        signedToken,
        expiresAt,
        active: true,
        createdAt: new Date().toISOString(),
      }),
      {
        access: "private",
        addRandomSuffix: false,
        allowOverwrite: false,
        contentType: "application/json",
      },
    );
    return reply(res, 201, { ok: true });
  } catch (error) {
    const message = error instanceof Error ? error.message : "storage_error";
    if (/already exists|overwrite|conflict/i.test(message)) {
      return reply(res, 409, { ok: false, error: "code_already_issued" });
    }
    return reply(res, 500, { ok: false, error: "storage_error", detail: message.slice(0, 160) });
  }
}
