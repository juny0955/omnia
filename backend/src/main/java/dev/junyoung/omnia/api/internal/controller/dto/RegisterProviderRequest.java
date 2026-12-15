package dev.junyoung.omnia.api.internal.controller.dto;

import dev.junyoung.omnia.llm.ApiType;

public record RegisterProviderRequest(String name, ApiType apiType, String baseUrl, String apiKey) {

	@Override
	public String toString() {
		return "RegisterProviderRequest[name=" + name + ", apiType=" + apiType + ", baseUrl=" + baseUrl + "]";
	}
}
