#!/usr/bin/env python3
"""
Genera la clave de firma del APK a partir de una frase secreta.

La misma frase produce siempre la misma clave y el mismo certificado, así que cada APK
nuevo se puede instalar encima del anterior. La frase vive solo en los secretos de GitHub
(MONSO_SIGNING_PASSPHRASE); en el repositorio no hay ninguna clave.

Uso: MONSO_SIGNING_PASSPHRASE=... python3 derive_keystore.py salida.p12
Escribe el almacén PKCS12 (alias «monso») e imprime su contraseña en la salida estándar.
"""
import datetime
import hashlib
import hmac
import os
import sys

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import NameOID

SALT = b"monso-launcher/apk-signing/v1"
E = 65537
SMALL_PRIMES = [p for p in range(3, 2000) if all(p % d for d in range(2, int(p ** 0.5) + 1))]


class Drbg:
    """Generador determinista: HMAC-SHA256 en modo contador."""

    def __init__(self, seed: bytes, label: bytes):
        self.key = hmac.new(seed, label, hashlib.sha256).digest()
        self.counter = 0
        self.buffer = b""

    def read(self, n: int) -> bytes:
        while len(self.buffer) < n:
            self.buffer += hmac.new(self.key, self.counter.to_bytes(8, "big"), hashlib.sha256).digest()
            self.counter += 1
        out, self.buffer = self.buffer[:n], self.buffer[n:]
        return out

    def below(self, limit: int) -> int:
        """Entero uniforme en [2, limit - 2]."""
        size = (limit.bit_length() + 7) // 8
        while True:
            value = int.from_bytes(self.read(size), "big") % limit
            if 2 <= value <= limit - 2:
                return value


def is_probable_prime(n: int, rng: Drbg, rounds: int = 48) -> bool:
    if n < 2:
        return False
    for p in SMALL_PRIMES:
        if n % p == 0:
            return n == p
    d, s = n - 1, 0
    while d % 2 == 0:
        d //= 2
        s += 1
    for _ in range(rounds):
        x = pow(rng.below(n), d, n)
        if x in (1, n - 1):
            continue
        for _ in range(s - 1):
            x = pow(x, 2, n)
            if x == n - 1:
                break
        else:
            return False
    return True


def prime(bits: int, rng: Drbg) -> int:
    while True:
        candidate = int.from_bytes(rng.read(bits // 8), "big")
        candidate |= (1 << (bits - 1)) | (1 << (bits - 2)) | 1
        if (candidate - 1) % E == 0:
            continue
        if is_probable_prime(candidate, rng):
            return candidate


def derive(passphrase: str):
    seed = hashlib.pbkdf2_hmac("sha256", passphrase.encode("utf-8"), SALT, 600_000, dklen=32)
    rng = Drbg(seed, b"rsa-2048")
    p = prime(1024, rng)
    q = prime(1024, rng)
    while q == p:
        q = prime(1024, rng)
    if p < q:
        p, q = q, p
    n = p * q
    phi = (p - 1) * (q - 1)
    d = pow(E, -1, phi)
    numbers = rsa.RSAPrivateNumbers(
        p=p,
        q=q,
        d=d,
        dmp1=d % (p - 1),
        dmq1=d % (q - 1),
        iqmp=pow(q, -1, p),
        public_numbers=rsa.RSAPublicNumbers(E, n),
    )
    key = numbers.private_key()

    name = x509.Name([
        x509.NameAttribute(NameOID.COMMON_NAME, "Monso Launcher"),
        x509.NameAttribute(NameOID.ORGANIZATION_NAME, "Monso"),
        x509.NameAttribute(NameOID.COUNTRY_NAME, "ES"),
    ])
    cert = (
        x509.CertificateBuilder()
        .subject_name(name)
        .issuer_name(name)
        .public_key(key.public_key())
        .serial_number(1)
        .not_valid_before(datetime.datetime(2026, 1, 1, tzinfo=datetime.timezone.utc))
        .not_valid_after(datetime.datetime(2076, 1, 1, tzinfo=datetime.timezone.utc))
        .sign(key, hashes.SHA256())
    )
    password = hmac.new(seed, b"keystore-password", hashlib.sha256).hexdigest()[:32]
    return key, cert, password


def main() -> None:
    passphrase = os.environ.get("MONSO_SIGNING_PASSPHRASE", "")
    if len(passphrase) < 12:
        sys.exit("MONSO_SIGNING_PASSPHRASE falta o es demasiado corta (mínimo 12 caracteres).")
    key, cert, password = derive(passphrase)
    blob = pkcs12.serialize_key_and_certificates(
        b"monso", key, cert, None, serialization.BestAvailableEncryption(password.encode("ascii"))
    )
    with open(sys.argv[1], "wb") as f:
        f.write(blob)
    print(password)
    sys.stderr.write("Certificado SHA-256: " + cert.fingerprint(hashes.SHA256()).hex() + "\n")


if __name__ == "__main__":
    main()
