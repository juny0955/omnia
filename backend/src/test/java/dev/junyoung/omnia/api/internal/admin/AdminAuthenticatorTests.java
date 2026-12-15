package dev.junyoung.omnia.api.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@DisplayName("관리자 비밀번호 검증")
class AdminAuthenticatorTests {

	private final String hash = new BCryptPasswordEncoder(4).encode("correct-password");
	private final AdminAuthenticator authenticator = new AdminAuthenticator(hash);

	@Test
	@DisplayName("올바른 비밀번호는 통과한다")
	void acceptsCorrectPassword() {
		assertThat(authenticator.matches("correct-password")).isTrue();
	}

	@Test
	@DisplayName("틀린 비밀번호와 null은 거부한다")
	void rejectsWrongPassword() {
		assertThat(authenticator.matches("wrong")).isFalse();
		assertThat(authenticator.matches("")).isFalse();
		assertThat(authenticator.matches(null)).isFalse();
	}

	@Test
	@DisplayName("bcrypt 형식이 아닌 해시는 기동 시점에 거부한다")
	void rejectsMalformedHash() {
		assertThatThrownBy(() -> new AdminAuthenticator("plain-password"))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new AdminAuthenticator(""))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new AdminAuthenticator("$2a$10$"))
			.isInstanceOf(IllegalStateException.class);
	}
}
