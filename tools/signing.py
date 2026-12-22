"""Use only in the isolated signing step. Certificate profile must remain stable."""
import os, base64, datetime as dt, pathlib, sys
from cryptography import x509
from cryptography.hazmat.primitives import serialization as ser, hashes
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.x509.oid import NameOID
os.umask(0o077)
out = pathlib.Path(sys.argv[1])
raw = base64.b64decode(os.environ.pop("RT_SIGNING_KEY").strip(),validate=True)
key = ser.load_der_private_key(raw,password=None)
if not isinstance(key,rsa.RSAPrivateKey) or key.key_size != 3072:
    raise ValueError("Expected RSA 3072")
name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,"Recovery Tool")])
cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
    .public_key(key.public_key()).serial_number(1)
    .not_valid_before(dt.datetime(2025,1,1)).not_valid_after(dt.datetime(2075,1,1))
    .sign(key,hashes.SHA256()))
(out/"key.pk8").write_bytes(raw)
(out/"cert.der").write_bytes(cert.public_bytes(ser.Encoding.DER))
