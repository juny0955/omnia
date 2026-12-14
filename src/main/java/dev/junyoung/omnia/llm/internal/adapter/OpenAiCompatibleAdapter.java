package dev.junyoung.omnia.llm.internal.adapter;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.llm.ApiType;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class OpenAiCompatibleAdapter implements ChatModelAdapter {

	private final LlmClientProperties properties;

	@Override
	public ApiType apiType() {
		return ApiType.OPENAI_COMPATIBLE;
	}

	@Override
	public ChatModel create(AdapterConfig config) {
		OpenAiChatOptions.Builder options = OpenAiChatOptions.builder()
			.apiKey(config.apiKey())
			.model(config.modelIdentifier())
			.timeout(properties.timeout())
			.maxRetries(properties.maxRetries());
		if (config.baseUrl() != null) {
			options.baseUrl(config.baseUrl());
		}
		return OpenAiChatModel.builder().options(options.build()).build();
	}
}
