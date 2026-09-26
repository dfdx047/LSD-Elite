#!/usr/bin/env python3
"""
Assina o catálogo remoto de modelos do LSD Elite (ECDSA P-256 / SHA-256).

  pip install cryptography
  python3 sign_catalog.py keygen            # cria private_key.pem (NUNCA publique) e mostra a chave pública
  python3 sign_catalog.py sign catalog.json # gera catalog.json.sig

Cole a chave pública mostrada no keygen em RemoteCatalog.PUBLIC_KEY (app) e publique
catalog.json + catalog.json.sig no repositório (ex.: DFDX047/lsdelite-catalog, branch main).
"""
import base64
import json
import sys
from pathlib import Path

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec

KEY = Path("private_key.pem")


def keygen():
    if KEY.exists():
        sys.exit("private_key.pem já existe — não sobrescrevo (perder a chave invalida o catálogo).")
    key = ec.generate_private_key(ec.SECP256R1())
    KEY.write_bytes(key.private_bytes(
        serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
    print_public(key)


def print_public(key):
    der = key.public_key().public_bytes(
        serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
    print("Chave pública (cole em RemoteCatalog.PUBLIC_KEY):")
    print(base64.b64encode(der).decode())


def sign(path):
    data = Path(path).read_bytes()
    json.loads(data)  # garante que é JSON válido antes de assinar
    key = serialization.load_pem_private_key(KEY.read_bytes(), password=None)
    sig = key.sign(data, ec.ECDSA(hashes.SHA256()))  # DER, igual ao SHA256withECDSA do Android
    Path(path + ".sig").write_text(base64.b64encode(sig).decode())
    print(f"Assinado: {path}.sig")


if __name__ == "__main__":
    if len(sys.argv) >= 2 and sys.argv[1] == "keygen":
        keygen()
    elif len(sys.argv) >= 3 and sys.argv[1] == "sign":
        sign(sys.argv[2])
    elif len(sys.argv) >= 2 and sys.argv[1] == "pubkey":
        print_public(serialization.load_pem_private_key(KEY.read_bytes(), password=None))
    else:
        print(__doc__)
