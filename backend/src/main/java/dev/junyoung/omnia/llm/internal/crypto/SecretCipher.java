package dev.junyoung.omnia.llm.internal.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.llm.MasterKeyNotConfiguredException;

/**
 * AES-256-GCM으로 비밀 값을 암호화한다. 저장 형식은 IV(12바이트) + 암호문 + 태그이고,
 * 소유 행의 id를 AAD로 묶어 다른 행으로 옮겨 붙인 암호문은 복호화되지 않는다.
 */
@Component
public class SecretCipher {

	private static final int KEY_BYTES = 32;
	private static final int IV_BYTES = 12;
	private static final int TAG_BITS = 128;
	private static final int TAG_BYTES = TAG_BITS / 8;

	private final SecureRandom random = new SecureRandom();
	private final SecretKeySpec key;

	// 키가 없어도 기동은 되고, 암복호화 시점에 거부한다.
	public SecretCipher(@Value("${omnia.llm.master-key:}") String masterKey) {
		this.key = masterKey == null || masterKey.isBlank() ? null : parse(masterKey.trim());
	}

	public byte[] encrypt(String plaintext, UUID ownerId) {
		SecretKeySpec k = requireKey();
		byte[] iv = new byte[IV_BYTES];
		random.nextBytes(iv);
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, k, new GCMParameterSpec(TAG_BITS, iv));
			cipher.updateAAD(aad(ownerId));
			byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
			byte[] result = new byte[IV_BYTES + encrypted.length];
			System.arraycopy(iv, 0, result, 0, IV_BYTES);
			System.arraycopy(encrypted, 0, result, IV_BYTES, encrypted.length);
			return result;
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("failed to encrypt secret", e);
		}
	}

	public String decrypt(byte[] data, UUID ownerId) {
		SecretKeySpec k = requireKey();
		if (data == null || data.length < IV_BYTES + TAG_BYTES) {
			throw new SecretDecryptionException("encrypted secret is too short");
		}
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES));
			cipher.updateAAD(aad(ownerId));
			return new String(cipher.doFinal(data, IV_BYTES, data.length - IV_BYTES), StandardCharsets.UTF_8);
		} catch (GeneralSecurityException e) {
			throw new SecretDecryptionException(e);
		}
	}

	private SecretKeySpec requireKey() {
		if (key == null) {
			throw new MasterKeyNotConfiguredException();
		}
		return key;
	}

	private static byte[] aad(UUID ownerId) {
		return ownerId.toString().getBytes(StandardCharsets.UTF_8);
	}

	private static SecretKeySpec parse(String base64) {
		byte[] bytes;
		try {
			bytes = Base64.getDecoder().decode(base64);
		} catch (IllegalArgumentException e) {
			throw new IllegalStateException("omnia.llm.master-key must be base64", e);
		}
		if (bytes.length != KEY_BYTES) {
			throw new IllegalStateException("omnia.llm.master-key must decode to 32 bytes");
		}
		return new SecretKeySpec(bytes, "AES");
	}
}
