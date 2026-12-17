package dev.junyoung.omnia.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;


@DisplayName("비밀 값 암호화")
class SecretCipherTests {

	private static final String KEY_A = Base64.getEncoder().encodeToString(new byte[32]);
	private static final String KEY_B = Base64.getEncoder().encodeToString(filled(7));

	private final SecretCipher cipher = new SecretCipher(KEY_A);
	private final UUID owner = UUID.randomUUID();

	@Test
	@DisplayName("암호화한 값을 같은 소유자로 복호화하면 원문이 나온다")
	void roundTrip() {
		byte[] encrypted = cipher.encrypt("sk-secret-값", owner);

		assertThat(cipher.decrypt(encrypted, owner)).isEqualTo("sk-secret-값");
	}

	@Test
	@DisplayName("기존 형식으로 저장된 LLM 키를 복호화한다")
	void decryptsExistingFormat() {
		byte[] stored = Base64.getDecoder().decode("AAECAwQFBgcICQoL5K5UM2OEopWuFX+OmHpvgc3GLbAmHsMDMOIakzIL");

		assertThat(cipher.decrypt(stored, UUID.fromString("123e4567-e89b-12d3-a456-426614174000")))
			.isEqualTo("legacy-llm-key");
	}

	@Test
	@DisplayName("마스터 키 설정 여부를 반환한다")
	void configured() {
		assertThat(cipher.isConfigured()).isTrue();
		for (String missing : new String[] {"", "  ", null}) {
			assertThat(new SecretCipher(missing).isConfigured()).isFalse();
		}
	}

	@Test
	@DisplayName("같은 값도 매번 다른 암호문이 된다")
	void randomIv() {
		assertThat(cipher.encrypt("same", owner)).isNotEqualTo(cipher.encrypt("same", owner));
	}

	@Test
	@DisplayName("암호문에 원문이 그대로 들어 있지 않다")
	void notPlain() {
		byte[] encrypted = cipher.encrypt("sk-plain-text-key", owner);

		assertThat(new String(encrypted, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("sk-plain");
	}

	@Test
	@DisplayName("암호문이 변조되면 복호화를 거부한다")
	void tampered() {
		byte[] encrypted = cipher.encrypt("secret", owner);
		encrypted[encrypted.length - 1] ^= 1;

		assertThatThrownBy(() -> cipher.decrypt(encrypted, owner)).isInstanceOf(SecretDecryptionException.class);
	}

	@Test
	@DisplayName("다른 마스터 키로는 복호화되지 않는다")
	void wrongKey() {
		byte[] encrypted = cipher.encrypt("secret", owner);

		assertThatThrownBy(() -> new SecretCipher(KEY_B).decrypt(encrypted, owner))
				.isInstanceOf(SecretDecryptionException.class);
	}

	@Test
	@DisplayName("다른 소유자 id로는 복호화되지 않는다")
	void wrongOwner() {
		byte[] encrypted = cipher.encrypt("secret", owner);

		assertThatThrownBy(() -> cipher.decrypt(encrypted, UUID.randomUUID()))
				.isInstanceOf(SecretDecryptionException.class);
	}

	@Test
	@DisplayName("너무 짧은 데이터는 복호화를 거부한다")
	void tooShort() {
		assertThatThrownBy(() -> cipher.decrypt(new byte[5], owner)).isInstanceOf(SecretDecryptionException.class);
	}

	@Test
	@DisplayName("마스터 키가 없으면 암호화와 복호화를 거부한다")
	void noMasterKey() {
		byte[] encrypted = cipher.encrypt("secret", owner);

		for (String missing : new String[] {"", "  ", null}) {
			SecretCipher noKey = new SecretCipher(missing);
			assertThatThrownBy(() -> noKey.encrypt("secret", owner)).isInstanceOf(MasterKeyNotConfiguredException.class);
			assertThatThrownBy(() -> noKey.decrypt(encrypted, owner)).isInstanceOf(MasterKeyNotConfiguredException.class);
		}
	}

	@Test
	@DisplayName("base64가 아니거나 32바이트가 아닌 마스터 키는 생성 시 거부한다")
	void invalidMasterKey() {
		String shortKey = Base64.getEncoder().encodeToString(new byte[16]);

		assertThatThrownBy(() -> new SecretCipher("not base64 !!")).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new SecretCipher(shortKey)).isInstanceOf(IllegalStateException.class);
	}

	private static byte[] filled(int value) {
		byte[] bytes = new byte[32];
		Arrays.fill(bytes, (byte) value);
		return bytes;
	}
}
