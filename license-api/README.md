# LunzTV License API

This project is deployed separately from the Android app with `license-api/` as its Vercel
Root Directory. Production domain: `https://lunztv-license-api.vercel.app`.

## Required environment

- `BLOB_READ_WRITE_TOKEN`: generated automatically when a **private** Vercel Blob store is
  connected to this project.
- `LUNZTV_ADMIN_KEY`: a long random secret used only by the Termux issuer. Configure it as
  an encrypted Production and Preview environment variable. Never put it in Git.

## Endpoints

- `POST /api/issue` — protected by `X-LunzTV-Admin-Key`; accepts a SHA-256 digest of a
  six-digit numeric code and its ECDSA/SHA-256 signed entitlement. It refuses an existing digest.
- `POST /api/validate` — accepts exactly six digits, hashes them, applies an IP attempt limit,
  and returns the signed entitlement only when the record exists and has not expired.
- `GET /api/health` — health check.

The raw numeric code is not stored. Blob paths are based on SHA-256(code); the corresponding
signed entitlement is stored in a private Blob object. The Android app verifies that entitlement
with its pinned ECDSA P-256 public key and caches it for offline use until expiry.

## Important security boundary

A six-digit numeric value has only about 20 bits of entropy. Random generation and uniqueness
prevent predictability and reuse, while server-side attempt limits make guessing harder; neither
can make the short code equivalent to a long cryptographic secret. The signed entitlement is
the cryptographic proof. Rate limiting backed by Blob is best-effort under concurrent requests;
a higher-volume production service should use an atomic rate-limit/database primitive.
