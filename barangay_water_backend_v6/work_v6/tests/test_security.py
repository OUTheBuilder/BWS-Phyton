from app.core.security import hash_password, verify_password, create_access_token

def test_password_hash_and_verify():
    raw = "Example-Strong-Passphrase-2026"
    hashed = hash_password(raw)
    assert raw != hashed
    assert verify_password(raw, hashed)
    assert not verify_password("wrong-password", hashed)

def test_token_creation():
    assert len(create_access_token("test-user")) > 20
