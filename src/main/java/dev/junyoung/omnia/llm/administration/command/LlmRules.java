package dev.junyoung.omnia.llm.administration.command;

import java.net.URI;
import java.net.URISyntaxException;

import dev.junyoung.omnia.llm.ApiType;

final class LlmRules {

	static final int NAME_MAX = 100;
	static final int BASE_URL_MAX = 500;
	static final int MODEL_IDENTIFIER_MAX = 200;

	private LlmRules() {
	}

	static String name(String name) {
		return required(name, "name", NAME_MAX);
	}

	static String modelIdentifier(String modelIdentifier) {
		return required(modelIdentifier, "modelIdentifier", MODEL_IDENTIFIER_MAX);
	}

	static ApiType apiType(ApiType apiType) {
		if (apiType == null) {
			throw new IllegalArgumentException("apiType must not be null");
		}
		return apiType;
	}

	static String apiKey(String apiKey) {
		if (apiKey == null || apiKey.isBlank()) {
			throw new IllegalArgumentException("apiKey must not be blank");
		}
		return apiKey.strip();
	}

	/** 비어 있으면 제공자 기본 주소를 쓴다는 뜻이다. */
	static String baseUrl(String baseUrl) {
		if (baseUrl == null || baseUrl.isBlank()) {
			return null;
		}
		String trimmed = baseUrl.strip();
		if (trimmed.length() > BASE_URL_MAX) {
			throw new IllegalArgumentException("baseUrl must be at most " + BASE_URL_MAX + " characters");
		}
		try {
			URI uri = new URI(trimmed);
			boolean http = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
			if (!http || uri.getHost() == null) {
				throw new IllegalArgumentException("baseUrl must be an http(s) URL");
			}
		} catch (URISyntaxException e) {
			throw new IllegalArgumentException("baseUrl must be an http(s) URL");
		}
		return trimmed;
	}

	private static String required(String value, String field, int max) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(field + " must not be blank");
		}
		String trimmed = value.strip();
		if (trimmed.length() > max) {
			throw new IllegalArgumentException(field + " must be at most " + max + " characters");
		}
		return trimmed;
	}
}
