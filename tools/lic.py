#!/usr/bin/env python3
"""Emissor offline de licenças LunzTV (ECDSA P-256 / SHA-256).

Mantenha lunz_private.pem exclusivamente com o administrador do LunzTV.
O APK contém somente a chave pública; a chave privada nunca deve ir ao Git.
"""
from __future__ import annotations

import argparse
import base64
import json
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec

ROOT = Path(__file__).resolve().parent
DEFAULT_KEY = ROOT / "lunz_private.pem"
ISSUED_LOG = ROOT / "licencas_emitidas.jsonl"


def b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).decode("ascii").rstrip("=")


def load_key(path: Path):
    if not path.is_file():
        raise SystemExit(
            f"Chave privada não encontrada: {path}\n"
            "Coloque lunz_private.pem ao lado do script ou use --key."
        )
    try:
        key = serialization.load_pem_private_key(path.read_bytes(), password=None)
    except (ValueError, TypeError) as exc:
        raise SystemExit(f"Não foi possível abrir a chave privada: {exc}") from exc
    if not isinstance(key, ec.EllipticCurvePrivateKey) or not isinstance(key.curve, ec.SECP256R1):
        raise SystemExit("A chave precisa ser ECDSA P-256 (prime256v1).")
    return key


def generate(args) -> str:
    key_path = Path(args.key).expanduser() if args.key else DEFAULT_KEY
    key = load_key(key_path)

    if args.tipo == "MENSAL":
        if not 1 <= args.days <= 3650:
            raise SystemExit("--dias precisa estar entre 1 e 3650.")
        expires = int((datetime.now(timezone.utc) + timedelta(days=args.days)).timestamp() * 1000)
        license_type = "MONTHLY"
    else:
        expires = 0
        license_type = "PERMANENT"

    license_id = args.id or uuid.uuid4().hex
    if not license_id or len(license_id) > 128 or any(ch.isspace() for ch in license_id):
        raise SystemExit("O ID precisa ter de 1 a 128 caracteres e não pode conter espaços.")

    payload = {
        "version": 1,
        "type": license_type,
        "expires": expires,
        "id": license_id,
    }
    payload_bytes = json.dumps(payload, sort_keys=True, separators=(",", ":")).encode("utf-8")
    signature = key.sign(payload_bytes, ec.ECDSA(hashes.SHA256()))
    token = "lunz-" + b64url(payload_bytes) + "." + b64url(signature)

    log_entry = {
        "id": license_id,
        "type": license_type,
        "expires": expires,
        "issued_utc": datetime.now(timezone.utc).isoformat(),
    }
    try:
        with ISSUED_LOG.open("a", encoding="utf-8") as log:
            log.write(json.dumps(log_entry, ensure_ascii=False) + "\n")
    except OSError as exc:
        raise SystemExit(f"Não foi possível registrar a emissão em {ISSUED_LOG.name}: {exc}") from exc

    print("\n========== LICENÇA LUNZTV ==========")
    print(token)
    print("\nTipo:", "Mensal" if license_type == "MONTHLY" else "Permanente")
    print("ID:", license_id)
    print("Validade:", f"{args.days} dias" if license_type == "MONTHLY" else "Sem expiração")
    print("Registro:", ISSUED_LOG.name)
    print("===================================\n")
    return token


def main() -> int:
    parser = argparse.ArgumentParser(description="Gera códigos assinados para o LunzTV")
    parser.add_argument("--tipo", choices=("MENSAL", "PERMANENTE"), default="MENSAL")
    parser.add_argument("--dias", type=int, default=30, help="Validade em dias para licença mensal")
    parser.add_argument("--id", help="ID exclusivo personalizado (opcional)")
    parser.add_argument("--key", help="Caminho da chave privada PEM (opcional)")
    args = parser.parse_args()
    generate(args)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
