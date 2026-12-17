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
			.apiKey(config.apiKey() == null ? "no-auth-placeholder" : config.apiKey())
			.model(config.modelIdentifier())
			.timeout(effective.timeout())
			.maxRetries(effective.maxRetries());
		if (config.baseUrl() != null) {
			options.baseUrl(config.baseUrl());
		}
		var builder = OpenAiChatModel.builder().options(options.build());
		if (config.apiKey() == null) {
			// SDK의 필수 키로 생성된 인증 헤더를 실제 요청에서 제거한다.
			builder.httpClientBuilderCustomizer(http -> http.interceptor(chain ->
				chain.proceed(chain.request().newBuilder().removeHeader("Authorization").build())));
		}
		return builder.build();
	}
}
