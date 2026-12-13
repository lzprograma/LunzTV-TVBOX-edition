import { get } from "@vercel/blob";

function reply(res: any, status: number, payload: Record<string, unknown>) {
  res.setHeader("Cache-Control", "no-store, max-age=0");
  res.setHeader("Pragma", "no-cache");
  return res.status(status).json(payload);
}

export default async function handler(req: any, res: any) {
  if (req.method !== "POST") return reply(res, 405, { valid: false, error: "method_not_allowed" });

  const code = String(req.body?.code ?? "").trim().toUpperCase();
  if (!/^[A-Z0-9]{6}$/.test(code)) return reply(res, 200, { valid: false });

  try {
    const blob = await get(`licenses/${code}.json`, { access: "private" });
    if (!blob) return reply(res, 200, { valid: false });

    const record = await new Response(blob.stream).json() as { code?: string; active?: boolean };
    const valid = record.active === true && record.code === code;
    return reply(res, 200, { valid });
  } catch {
    return reply(res, 503, { valid: false, error: "license_service_unavailable" });
  }
}
