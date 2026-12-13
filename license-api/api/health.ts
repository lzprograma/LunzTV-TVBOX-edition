export default function handler(_req: any, res: any) {
  res.setHeader("Cache-Control", "no-store");
  return res.status(200).json({ service: "LunzTV License API", status: "ok" });
}
