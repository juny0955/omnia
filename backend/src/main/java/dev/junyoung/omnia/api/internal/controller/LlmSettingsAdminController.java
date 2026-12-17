package dev.junyoung.omnia.api.internal.controller;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.llm.administration.LlmSettingsAdministration;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
class LlmSettingsAdminController {

	private final LlmSettingsAdministration settings;

	@GetMapping("/api/admin/settings/llm")
	LlmSettingsAdministration.Settings get() {
		return settings.get();
	}

	@PatchMapping("/api/admin/settings/llm")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void update(@RequestBody Map<String, Object> body) {
		if (!Set.of("timeoutSeconds", "maxRetries", "clear").containsAll(body.keySet()))
			throw new IllegalArgumentException("알 수 없는 설정 이름입니다");
		Set<String> clear = new HashSet<>();
		if (body.containsKey("clear")) {
			if (!(body.get("clear") instanceof List<?> names))
				throw new IllegalArgumentException("clear는 배열이어야 합니다");
			for (Object name : names) {
				if (!(name instanceof String field))
					throw new IllegalArgumentException("clear의 이름은 문자열이어야 합니다");
				clear.add(field);
			}
		}
		settings.update(number(body, "timeoutSeconds"), number(body, "maxRetries"), clear);
	}

	private Integer number(Map<String, Object> body, String name) {
		if (!body.containsKey(name)) return null;
		if (!(body.get(name) instanceof Integer value))
			throw new IllegalArgumentException(name + "은 정수여야 합니다");
		return value;
	}
}
