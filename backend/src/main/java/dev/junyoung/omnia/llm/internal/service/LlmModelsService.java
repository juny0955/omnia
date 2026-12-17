package dev.junyoung.omnia.llm.internal.service;

import java.util.UUID;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;

import dev.junyoung.omnia.llm.administration.exception.ModelNotFoundException;
import dev.junyoung.omnia.llm.internal.adapter.AdapterConfig;
import dev.junyoung.omnia.llm.internal.adapter.ChatModelFactory;
import dev.junyoung.omnia.llm.internal.cache.ModelClientCache;
import dev.junyoung.omnia.crypto.SecretCipher;
import dev.junyoung.omnia.llm.internal.repository.ModelRepository.ClientSource;
import dev.junyoung.omnia.llm.internal.repository.ModelRepository;
import dev.junyoung.omnia.llm.models.LlmModels;
import dev.junyoung.omnia.llm.models.ModelUnavailableException;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class LlmModelsService implements LlmModels {

	private final ModelRepository models;
	private final SecretCipher cipher;
	private final ChatModelFactory factory;
	private final ModelClientCache cache;

	@Override
	public ChatClient chatClient(UUID modelId) {
		ChatClient cached = cache.get(modelId);
		if (cached != null) {
			return cached;
		}
		return cache.getOrCreate(modelId, () -> createClient(modelId));
	}

	private ChatClient createClient(UUID modelId) {
		ClientSource source = models.findClientSource(modelId).orElseThrow(() -> new ModelNotFoundException(modelId));
		if (!source.enabled()) {
			throw new ModelUnavailableException(modelId);
		}
		String apiKey = source.apiKey() == null ? null : cipher.decrypt(source.apiKey(), source.providerId());
		ChatModel chatModel = factory.create(source.apiType(),
			new AdapterConfig(source.baseUrl(), apiKey, source.modelIdentifier()));
		return cache.putIfAbsent(modelId, source.providerId(), ChatClient.builder(chatModel).build());
	}

	@Override
	public String modelIdentifier(UUID modelId) {
		return models.findModelIdentifier(modelId).orElseThrow(() -> new ModelNotFoundException(modelId));
	}
}
