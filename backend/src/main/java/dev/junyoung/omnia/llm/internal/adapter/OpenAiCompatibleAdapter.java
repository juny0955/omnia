package dev.junyoung.omnia.llm.internal.adapter;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.llm.ApiType;
import dev.junyoung.omnia.llm.internal.service.LlmSettingsService;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class OpenAiCompatibleAdapter implements ChatModelAdapter {

	private final LlmSettingsService settings;

	@Override
	public ApiType apiType() {
		return ApiType.OPENAI_COMPATIBLE;
	}

	@Override
	public ChatModel create(AdapterConfig config) {
		var effective = settings.clientSettings();
		OpenAiChatOptions.Builder options = OpenAiChatOptions.builder()
			.apiKey(config.apiKey())
			.model(config.modelIdentifier())
			.timeout(effective.timeout())
			.maxRetries(effective.maxRetries());
		if (config.baseUrl() != null) {
			options.baseUrl(config.baseUrl());
		}
		return OpenAiChatModel.builder().options(options.build()).build();
	}
}
