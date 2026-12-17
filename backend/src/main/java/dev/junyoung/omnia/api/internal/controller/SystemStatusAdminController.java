package dev.junyoung.omnia.api.internal.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.crypto.SecretCipher;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
class SystemStatusAdminController {

	private final SecretCipher cipher;

	@GetMapping("/api/admin/settings/system")
	SystemStatusResponse status() {
		return new SystemStatusResponse(cipher.isConfigured());
	}

	record SystemStatusResponse(boolean masterKeyConfigured) {
	}
}
