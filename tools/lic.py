#!/usr/bin/env python3
"""Emissor LunzTV: códigos numéricos únicos de seis dígitos + recibo ECDSA/SHA-256.

O código curto é um identificador aleatório; o serviço guarda apenas SHA-256(code)
e entrega ao app o token assinado correspondente depois da validação.
"""
from __future__ import annotations

import argparse
import base64
import getpass
import hashlib
import json
import os
import secrets
import urllib.error
import urllib.request
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec

ROOT = Path(__file__).resolve().parent
DEFAULT_KEY = ROOT / "lunz_private.pem"
ISSUED_LOG = ROOT / "licencas_emitidas.jsonl"
DEFAULT_API = "https://lunztv-license-api.vercel.app/api/issue"
CODE_SPACE = 1_000_000


def b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).decode("ascii").rstrip("=")


def code_digest(code: str) -> str:
    return hashlib.sha256(code.encode("ascii")).hexdigest()


def load_key(path: Path):
    if not path.is_file():
        raise SystemExit(
            f"Chave privada não encontrada: {path}\n"
            "Coloque lunz_private.pem ao lado de lic.py ou use --key."
        )
    try:
        key = serialization.load_pem_private_key(path.read_bytes(), password=None)
    except (ValueError, TypeError) as exc:
        raise SystemExit(f"Não foi possível abrir a chave privada: {exc}") from exc
    if not isinstance(key, ec.EllipticCurvePrivateKey) or not isinstance(key.curve, ec.SECP256R1):
        raise SystemExit("A chave precisa ser ECDSA P-256 (prime256v1).")
    return key


def load_local_hashes() -> set[str]:
    used: set[str] = set()
    if not ISSUED_LOG.exists():
        return used
    with ISSUED_LOG.open("r", encoding="utf-8") as log:
        for line_number, line in enumerate(log, 1):
            if not line.strip():
                continue
            try:
                item = json.loads(line)
                digest = item.get("code_sha256")
                if digest:
                    if not isinstance(digest, str) or len(digest) != 64:
                        raise ValueError("hash inválido")
                    used.add(digest)
            except (json.JSONDecodeError, ValueError, AttributeError) as exc:
                raise SystemExit(f"Registro inválido na linha {line_number}: {exc}") from exc
    return used


def signed_entitlement(key, license_id: str, expires_at: int) -> str:
    payload = {
        "version": 1,
        "type": "MONTHLY",
        "expires": expires_at,
        "id": license_id,
    }
    payload_bytes = json.dumps(
        payload, sort_keys=True, separators=(",", ":")
    ).encode("utf-8")
    signature = key.sign(payload_bytes, ec.ECDSA(hashes.SHA256()))
    return "lunz-" + b64url(payload_bytes) + "." + b64url(signature)


def reserve_code(api_url: str, admin_key: str, code_hash: str, token: str, expires_at: int) -> bool:
    body = json.dumps({
        "codeHash": code_hash,
        "signedToken": token,
        "expiresAt": expires_at,
    }).encode("utf-8")
    request = urllib.request.Request(
        api_url,
        data=body,
        headers={
            "Content-Type": "application/json",
            "Accept": "application/json",
            "X-LunzTV-Admin-Key": admin_key,
        },
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            result = json.loads(response.read().decode("utf-8"))
            if response.status == 201 and result.get("ok") is True:
                return True
            raise SystemExit(f"Resposta inesperada do emissor HTTP {response.status}: {result}")
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")[:300]
        if exc.code == 409:
            return False
        raise SystemExit(f"Falha ao registrar código (HTTP {exc.code}): {detail}") from exc
    except urllib.error.URLError as exc:
        raise SystemExit(f"Não foi possível alcançar a API de licenças: {exc.reason}") from exc


def issue_one(key, api_url: str, admin_key: str, days: int, local_hashes: set[str]) -> str:
    now = datetime.now(timezone.utc)
    expires_at = int((now + timedelta(days=days)).timestamp() * 1000)
    license_id = uuid.uuid4().hex
    token = signed_entitlement(key, license_id, expires_at)

    # secrets.randbelow uses the OS-backed cryptographic random source and avoids modulo bias.
    # The API is the global uniqueness authority; local hashes are an additional guard.
    for _ in range(5000):
        code = f"{secrets.randbelow(CODE_SPACE):06d}"
        digest = code_digest(code)
        if digest in local_hashes:
            continue
        if reserve_code(api_url, admin_key, digest, token, expires_at):
            with ISSUED_LOG.open("a", encoding="utf-8") as log:
                log.write(json.dumps({
                    "id": license_id,
                    "code_sha256": digest,
                    "expires": expires_at,
                    "issued_utc": now.isoformat(),
                }, ensure_ascii=False) + "\n")
            local_hashes.add(digest)
            return code
    raise SystemExit("Não foi possível reservar um código único após 5.000 tentativas.")


def main() -> int:
    parser = argparse.ArgumentParser(description="Emissor LunzTV de códigos numéricos de seis dígitos.")
    parser.add_argument("-n", "--count", type=int, default=1, help="quantidade de licenças (padrão: 1)")
    parser.add_argument("--dias", type=int, default=30, help="validade em dias (padrão: 30)")
    parser.add_argument("--api-url", default=os.environ.get("LUNZTV_LICENSE_ISSUE_URL", DEFAULT_API))
    parser.add_argument("--admin-key", default=os.environ.get("LUNZTV_ADMIN_KEY"))
    parser.add_argument("--key", default=str(DEFAULT_KEY), help="caminho da chave privada PEM")
    args = parser.parse_args()

    if args.count < 1:
        raise SystemExit("--count precisa ser pelo menos 1.")
    if not 1 <= args.dias <= 3650:
        raise SystemExit("--dias precisa estar entre 1 e 3650.")
    if not args.api_url.startswith("https://"):
        raise SystemExit("A URL do emissor precisa usar HTTPS.")

    admin_key = args.admin_key or getpass.getpass("Chave administrativa do emissor: ")
    if not admin_key:
        raise SystemExit("A chave administrativa é obrigatória.")

    key = load_key(Path(args.key).expanduser())
    local_hashes = load_local_hashes()
    print("Reservando códigos únicos no registro central...")
    for index in range(args.count):
        code = issue_one(key, args.api_url, admin_key, args.dias, local_hashes)
        print(f"{index + 1:02d}: {code}")
    print(f"\nValidade: {args.dias} dias a partir da emissão.")
    print("O app consulta a API na ativação e depois verifica o recibo ECDSA/SHA-256 offline.")
    print(f"Registro local de hashes: {ISSUED_LOG}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
