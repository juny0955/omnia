package dev.junyoung.omnia.llm.internal.adapter;

import java.time.Duration;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.llm.ApiType;

@Component
class OpenAiCompatibleAdapter implements ChatModelAdapter {

	private static final Duration TIMEOUT = Duration.ofSeconds(120);
	private static final int MAX_RETRIES = 1;

	@Override
	public ApiType apiType() {
		return ApiType.OPENAI_COMPATIBLE;
	}

	@Override
	public ChatModel create(AdapterConfig config) {
		OpenAiChatOptions.Builder options = OpenAiChatOptions.builder()
			.apiKey(config.apiKey())
			.model(config.modelIdentifier())
			.timeout(TIMEOUT)
			.maxRetries(MAX_RETRIES);
		if (config.baseUrl() != null) {
			options.baseUrl(config.baseUrl());
		}
		return OpenAiChatModel.builder().options(options.build()).build();
	}
}
