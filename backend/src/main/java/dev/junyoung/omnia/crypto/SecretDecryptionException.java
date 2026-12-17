package dev.junyoung.omnia.crypto;

public class SecretDecryptionException extends RuntimeException {

	public SecretDecryptionException(Throwable cause) {
		super("failed to decrypt secret", cause);
	}

	public SecretDecryptionException(String message) {
		super(message);
	}
}
