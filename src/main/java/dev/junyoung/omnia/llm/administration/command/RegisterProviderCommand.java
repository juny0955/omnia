package dev.junyoung.omnia.llm.administration.command;

import dev.junyoung.omnia.llm.ApiType;

/** provider 등록 요청. baseUrl이 없으면 제공자 기본 주소를 쓴다. */
public record RegisterProviderCommand(String name, ApiType apiType, String baseUrl, String apiKey) {

	public RegisterProviderCommand {
		name = LlmRules.name(name);
		apiType = LlmRules.apiType(apiType);
		baseUrl = LlmRules.baseUrl(baseUrl);
		apiKey = LlmRules.apiKey(apiKey);
	}

	@Override
	public String toString() {
		return "RegisterProviderCommand[name=" + name + ", apiType=" + apiType + ", baseUrl=" + baseUrl + "]";
	}
}
