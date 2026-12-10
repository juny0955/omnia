package dev.junyoung.omnia.api.internal.admin;

import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class AdminAuthenticator {

	private static final Pattern BCRYPT = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");

	private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
	private final String passwordHash;

	// 셸에서 따옴표 없이 넘기면 $ 이하가 변수로 치환되어 깨지므로 기동 시점에 형식을 확인한다.
	public AdminAuthenticator(@Value("${omnia.admin.password-hash}") String passwordHash) {
		if (passwordHash == null || !BCRYPT.matcher(passwordHash).matches()) {
			throw new IllegalStateException("omnia.admin.password-hash must be a bcrypt hash");
		}
		this.passwordHash = passwordHash;
	}

	public boolean matches(String rawPassword) {
		return rawPassword != null && encoder.matches(rawPassword, passwordHash);
	}
}
