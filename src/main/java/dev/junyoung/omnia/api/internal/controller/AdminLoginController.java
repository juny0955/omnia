package dev.junyoung.omnia.api.internal.controller;

import java.time.Duration;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.api.internal.admin.AdminAuthenticator;
import dev.junyoung.omnia.api.internal.admin.AdminToken;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.api.internal.admin.LoginAttemptLimiter;
import dev.junyoung.omnia.api.internal.controller.dto.LoginRequest;
import dev.junyoung.omnia.api.internal.controller.dto.LoginResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
class AdminLoginController {

	private final AdminAuthenticator authenticator;
	private final AdminTokenStore tokenStore;
	private final LoginAttemptLimiter limiter;

	@PostMapping("/login")
	ResponseEntity<LoginResponse> login(@RequestBody LoginRequest request, HttpServletRequest http) {
		String client = http.getRemoteAddr();

		Duration locked = limiter.remainingLock(client);
		if (!locked.isZero()) {
			long retryAfter = (long) Math.ceil(locked.toMillis() / 1000.0);
			return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter))
				.build();
		}
		if (!authenticator.matches(request.password())) {
			limiter.recordFailure(client);
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
		}
		limiter.recordSuccess(client);
		AdminToken issued = tokenStore.issue();
		return ResponseEntity.ok(new LoginResponse(issued.token(), issued.expiresAt()));
	}
}
