package dev.junyoung.omnia.llm.internal.service;

import java.time.Duration;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.llm.administration.LlmSettingsAdministration;
import dev.junyoung.omnia.llm.internal.adapter.LlmClientProperties;
import dev.junyoung.omnia.llm.internal.cache.ModelClientCache;
import dev.junyoung.omnia.llm.internal.repository.LlmSettingsRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class LlmSettingsService implements LlmSettingsAdministration {

	private final LlmSettingsRepository repository;
	private final LlmClientProperties properties;
	private final ModelClientCache cache;

	@Override
	@Transactional(readOnly = true)
	public Settings get() {
		var stored = repository.get(false);
		return new Settings(value(stored.timeout(), properties.timeout() == null ? null : (int) properties.timeout().toSeconds(),
			(int) LlmClientProperties.DEFAULT_TIMEOUT.toSeconds()),
			value(stored.retries(), properties.maxRetries(), LlmClientProperties.DEFAULT_MAX_RETRIES));
	}

	public ClientSettings clientSettings() {
		var stored = repository.get(false);
		Duration timeout = stored.timeout() != null ? Duration.ofSeconds(stored.timeout())
			: properties.timeout() != null ? properties.timeout() : LlmClientProperties.DEFAULT_TIMEOUT;
		int retries = stored.retries() != null ? stored.retries()
			: properties.maxRetries() != null ? properties.maxRetries() : LlmClientProperties.DEFAULT_MAX_RETRIES;
		return new ClientSettings(timeout, retries);
	}

	public record ClientSettings(Duration timeout, int maxRetries) { }

	private Value value(Integer stored, Integer configured, int defaultValue) {
		int fallback = configured == null ? defaultValue : configured;
		Source fallbackSource = configured == null ? Source.DEFAULT : Source.CONFIGURATION;
		return new Value(stored == null ? fallback : stored, stored == null ? fallbackSource : Source.DATABASE,
			fallback, fallbackSource);
	}

	@Override
	@Transactional
	public void update(Integer timeoutSeconds, Integer maxRetries, Set<String> clear) {
		if (!Set.of("timeoutSeconds", "maxRetries").containsAll(clear))
			throw new IllegalArgumentException("알 수 없는 설정 이름입니다");
		if ((timeoutSeconds != null && clear.contains("timeoutSeconds")) || (maxRetries != null && clear.contains("maxRetries")))
			throw new IllegalArgumentException("값 변경과 재정의 해제를 동시에 지정할 수 없습니다");
		if (timeoutSeconds != null && (timeoutSeconds < 10 || timeoutSeconds > 1800))
			throw new IllegalArgumentException("시간 제한은 10~1800초여야 합니다");
		if (maxRetries != null && (maxRetries < 0 || maxRetries > 5))
			throw new IllegalArgumentException("재시도 횟수는 0~5여야 합니다");
		var old = repository.get(true);
		Integer timeout = clear.contains("timeoutSeconds") ? null : timeoutSeconds != null ? timeoutSeconds : old.timeout();
		Integer retries = clear.contains("maxRetries") ? null : maxRetries != null ? maxRetries : old.retries();
		if (!java.util.Objects.equals(timeout, old.timeout()) || !java.util.Objects.equals(retries, old.retries())) {
			repository.update(timeout, retries);
			cache.invalidateAll();
		}
	}
}
