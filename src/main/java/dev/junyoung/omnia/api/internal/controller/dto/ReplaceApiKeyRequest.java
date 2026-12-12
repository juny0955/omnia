package dev.junyoung.omnia.api.internal.controller.dto;

public record ReplaceApiKeyRequest(String apiKey) {

	@Override
	public String toString() {
		return "ReplaceApiKeyRequest[]";
	}
}
