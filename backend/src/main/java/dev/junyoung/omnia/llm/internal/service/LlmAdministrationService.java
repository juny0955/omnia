package dev.junyoung.omnia.llm.internal.service;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.crypto.MasterKeyNotConfiguredException;
import dev.junyoung.omnia.llm.administration.LlmAdministration;
import dev.junyoung.omnia.llm.administration.command.RegisterModelCommand;
import dev.junyoung.omnia.llm.administration.command.RegisterProviderCommand;
import dev.junyoung.omnia.llm.administration.command.UpdateModelCommand;
import dev.junyoung.omnia.llm.administration.command.UpdateProviderCommand;
import dev.junyoung.omnia.llm.administration.exception.DuplicateModelException;
import dev.junyoung.omnia.llm.administration.exception.DuplicateProviderException;
import dev.junyoung.omnia.llm.administration.exception.ModelNotFoundException;
import dev.junyoung.omnia.llm.administration.exception.ProviderInUseException;
import dev.junyoung.omnia.llm.administration.exception.ProviderNotFoundException;
import dev.junyoung.omnia.llm.administration.summary.ModelSummary;
import dev.junyoung.omnia.llm.administration.summary.ProviderSummary;
import dev.junyoung.omnia.llm.internal.cache.ModelClientCache;
import dev.junyoung.omnia.crypto.SecretCipher;
import dev.junyoung.omnia.crypto.SecretDecryptionException;
import dev.junyoung.omnia.llm.internal.repository.ModelRepository;
import dev.junyoung.omnia.llm.internal.repository.ProviderRepository.ProviderRow;
import dev.junyoung.omnia.llm.internal.repository.ProviderRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class LlmAdministrationService implements LlmAdministration {

	private static final int VISIBLE_KEY_CHARS = 4;
	private static final String MASK = "****";

	private final ProviderRepository providers;
	private final ModelRepository models;
	private final SecretCipher cipher;
	private final ModelClientCache cache;

	@Override
	@Transactional
	public UUID registerProvider(RegisterProviderCommand command) {
		UUID id = UUID.randomUUID();
		byte[] encrypted = command.apiKey() == null ? null : cipher.encrypt(command.apiKey(), id);
		try {
			providers.insert(id, command.name(), command.apiType(), command.baseUrl(), encrypted);
		} catch (DuplicateKeyException e) {
			throw new DuplicateProviderException(command.name());
		}
		return id;
	}

	@Override
	@Transactional(readOnly = true)
	public List<ProviderSummary> listProviders() {
		return providers.list().stream().map(this::toSummary).toList();
	}

	@Override
	@Transactional
	public void updateProvider(UpdateProviderCommand command) {
		boolean updated;
		try {
			updated = providers.update(command.providerId(), command.name(), command.baseUrl(), command.enabled());
		} catch (DuplicateKeyException e) {
			throw new DuplicateProviderException(command.name());
		}
		if (!updated) {
			throw new ProviderNotFoundException(command.providerId());
		}
		cache.invalidateProvider(command.providerId());
	}

	@Override
	@Transactional
	public void replaceApiKey(UUID providerId, String apiKey) {
		if (providerId == null) {
			throw new IllegalArgumentException("providerId must not be null");
		}
		if (apiKey == null || apiKey.isBlank()) {
			throw new IllegalArgumentException("apiKey must not be blank");
		}
		byte[] encrypted = cipher.encrypt(apiKey.strip(), providerId);
		if (!providers.updateApiKey(providerId, encrypted)) {
			throw new ProviderNotFoundException(providerId);
		}
		cache.invalidateProvider(providerId);
	}

	@Override
	@Transactional
	public void deleteProvider(UUID providerId) {
		requireProvider(providerId);
		if (providers.hasModels(providerId)) {
			throw new ProviderInUseException(providerId);
		}
		providers.delete(providerId);
	}

	@Override
	@Transactional
	public UUID registerModel(RegisterModelCommand command) {
		requireProvider(command.providerId());
		try {
			return models.insert(command.providerId(), command.modelIdentifier());
		} catch (DuplicateKeyException e) {
			throw new DuplicateModelException(command.modelIdentifier());
		}
	}

	@Override
	@Transactional(readOnly = true)
	public List<ModelSummary> listModels(UUID providerId) {
		requireProvider(providerId);
		return models.listByProvider(providerId);
	}

	@Override
	@Transactional
	public void updateModel(UpdateModelCommand command) {
		boolean updated;
		try {
			updated = models.update(command.modelId(), command.modelIdentifier(), command.enabled());
		} catch (DuplicateKeyException e) {
			throw new DuplicateModelException(command.modelIdentifier());
		}
		if (!updated) {
			throw new ModelNotFoundException(command.modelId());
		}
		cache.invalidateModel(command.modelId());
	}

	@Override
	@Transactional
	public void deleteModel(UUID modelId) {
		if (modelId == null || !models.delete(modelId)) {
			throw new ModelNotFoundException(modelId);
		}
		cache.invalidateModel(modelId);
	}

	private void requireProvider(UUID providerId) {
		if (providerId == null || !providers.exists(providerId)) {
			throw new ProviderNotFoundException(providerId);
		}
	}

	private ProviderSummary toSummary(ProviderRow row) {
		return new ProviderSummary(row.id(), row.name(), row.apiType(), row.baseUrl(), maskedKey(row), row.enabled(),
			row.createdAt(), row.updatedAt());
	}

	private String maskedKey(ProviderRow row) {
		if (row.apiKey() == null) {
			return null;
		}
		try {
			String key = cipher.decrypt(row.apiKey(), row.id());
			return key.length() > VISIBLE_KEY_CHARS * 2
				? MASK + key.substring(key.length() - VISIBLE_KEY_CHARS)
				: MASK;
		} catch (MasterKeyNotConfiguredException | SecretDecryptionException e) {
			return null;
		}
	}
}
