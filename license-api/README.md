# LunzTV License API

This project is deployed separately from the Android app using the `license-api/` directory as the Vercel project root.

## Environment

- `BLOB_READ_WRITE_TOKEN`: automatically added when a private Vercel Blob store is connected.
- `LUNZTV_ADMIN_KEY`: secret used only by the Termux issuer when reserving new codes.

## Endpoints

- `POST /api/issue` — protected by `X-LunzTV-Admin-Key`; reserves a globally unique six-character alphanumeric code in private Blob storage.
- `POST /api/validate` — checks whether a code exists and is active.
- `GET /api/health` — health check.

Codes are random, six characters from A-Z and 0-9. Blob object creation uses a fixed path and refuses overwrites. The issuer retries collisions, and the central store is the authority for uniqueness.

The Android app needs network access for first activation. After successful activation, the local activation flag is cached on that device.
