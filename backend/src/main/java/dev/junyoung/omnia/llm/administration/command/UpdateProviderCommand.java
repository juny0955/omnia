package dev.junyoung.omnia.llm.administration.command;

import java.util.UUID;

/** provider 수정 요청. API 방식과 키는 바꾸지 않는다. */
public record UpdateProviderCommand(UUID providerId, String name, String baseUrl, boolean enabled) {

	public UpdateProviderCommand {
		if (providerId == null) {
			throw new IllegalArgumentException("providerId must not be null");
		}
		name = LlmRules.name(name);
		baseUrl = LlmRules.baseUrl(baseUrl);
	}
}
