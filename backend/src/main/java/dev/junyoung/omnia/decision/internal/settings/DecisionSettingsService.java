package dev.junyoung.omnia.decision.internal.settings;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import dev.junyoung.omnia.crypto.SecretCipher;
import dev.junyoung.omnia.decision.internal.jev.JevProperties;
import dev.junyoung.omnia.decision.internal.persistence.jooq.tables.records.SettingRecord;
import dev.junyoung.omnia.decision.settings.DecisionSettings;
import dev.junyoung.omnia.decision.settings.DecisionSettingsAdministration;
import jakarta.annotation.PostConstruct;

@Service
public class DecisionSettingsService implements DecisionSettings, DecisionSettingsAdministration {
	// 이 UUID를 바꾸면 저장된 키를 복호화할 수 없다.
	private static final UUID KEY_AAD = UUID.fromString("7c7e1384-f8f8-4dcc-9f0a-9804c3e81e11");
	private static final Set<String> FIELDS = Set.of("enabled", "jevApiKey", "jevModel", "jevTimeoutSeconds", "toolCallsPerMinute");
	private final DecisionSettingsRepository repository;
	private final SecretCipher cipher;
	private final JevProperties properties;
	private final Integer configuredLimit;
	private volatile Snapshot snapshot;

	public record Snapshot(String apiKey, String model, Duration timeout, int callsPerMinute, Settings settings) {
		@Override public String toString() { return "DecisionSettingsSnapshot"; }
	}

	public DecisionSettingsService(DecisionSettingsRepository repository, SecretCipher cipher, JevProperties properties, Environment environment) {
		this.repository = repository;
		this.cipher = cipher;
		this.properties = properties;
		this.configuredLimit = environment.getProperty("omnia.mcp.decision.calls-per-minute", Integer.class);
	}

	@PostConstruct
	void initialize() { snapshot = resolve(repository.get()); }

	public Snapshot snapshot() { return snapshot; }
	@Override public boolean enabled() { return snapshot.settings().enabled().value(); }
	@Override public int toolCallsPerMinute() { return snapshot.callsPerMinute(); }
	@Override public Settings get() { return snapshot.settings(); }

	@Transactional
	@Override
	public void update(Map<String, Object> changes) {
		for (String name : changes.keySet())
			if (!FIELDS.contains(name) && !name.equals("clear")) throw new IllegalArgumentException("알 수 없는 설정 이름입니다: " + name);
		Object clearValue = changes.getOrDefault("clear", List.of());
		if (!(clearValue instanceof List<?> clear)) throw new IllegalArgumentException("clear는 배열이어야 합니다");
		for (Object name : clear) {
			if (!(name instanceof String field) || !FIELDS.contains(field)) throw new IllegalArgumentException("알 수 없는 재정의 해제 항목입니다: " + name);
			if (changes.containsKey(field)) throw new IllegalArgumentException(label(field) + "의 값 변경과 재정의 해제를 동시에 지정할 수 없습니다");
		}
		Boolean enabled = bool(changes, "enabled");
		String key = string(changes, "jevApiKey");
		String model = string(changes, "jevModel");
		Integer timeout = number(changes, "jevTimeoutSeconds", 1, 60);
		Integer limit = number(changes, "toolCallsPerMinute", 1, 600);
		if (model != null && (model.isBlank() || model.length() > 100)) throw new IllegalArgumentException("Jev 모델은 1~100자여야 합니다");
		byte[] encrypted = key == null ? null : cipher.encrypt(key, KEY_AAD);
		SettingRecord row = repository.lock();
		if (enabled != null || clear.contains("enabled")) row.setEnabled(enabled);
		if (key != null || clear.contains("jevApiKey")) row.setJevApiKey(encrypted);
		if (model != null || clear.contains("jevModel")) row.setJevModel(model);
		if (timeout != null || clear.contains("jevTimeoutSeconds")) row.setJevTimeoutSeconds(timeout);
		if (limit != null || clear.contains("toolCallsPerMinute")) row.setToolCallsPerMinute(limit);
		Snapshot next = resolve(row);
		if (next.settings().enabled().value() && (next.apiKey() == null || next.apiKey().isBlank()))
			throw new IllegalArgumentException("Jev API 키를 먼저 설정해야 합니다");
		repository.save(row);
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override public void afterCommit() { snapshot = next; }
		});
	}

	private static Boolean bool(Map<String, Object> changes, String name) {
		if (!changes.containsKey(name)) return null;
		if (!(changes.get(name) instanceof Boolean value)) throw new IllegalArgumentException(label(name) + "은 참 또는 거짓이어야 합니다");
		return value;
	}
	private static String string(Map<String, Object> changes, String name) {
		if (!changes.containsKey(name)) return null;
		if (!(changes.get(name) instanceof String value)) throw new IllegalArgumentException(label(name) + (name.equals("jevApiKey") ? "는" : "은") + " 문자열이어야 합니다");
		return value;
	}
	private static Integer number(Map<String, Object> changes, String name, int min, int max) {
		if (!changes.containsKey(name)) return null;
		Object value = changes.get(name);
		if (!(value instanceof Integer n) || n < min || n > max) throw new IllegalArgumentException(label(name) + (name.equals("jevTimeoutSeconds") ? "은 " : "는 ") + min + "~" + max + (name.equals("jevTimeoutSeconds") ? "초" : "회") + "여야 합니다");
		return n;
	}
	private static String label(String name) {
		return switch (name) {
			case "enabled" -> "판단 모델 사용";
			case "jevApiKey" -> "Jev API 키";
			case "jevModel" -> "Jev 모델";
			case "jevTimeoutSeconds" -> "Jev 시간 제한";
			case "toolCallsPerMinute" -> "판단 도구 분당 호출 한도";
			default -> name;
		};
	}
	private Snapshot resolve(SettingRecord row) {
		String fallbackKey = properties.apiKey();
		boolean keyConfigured = fallbackKey != null && !fallbackKey.isBlank();
		Source keySource = keyConfigured ? Source.CONFIGURATION : Source.DEFAULT;
		String key = row.getJevApiKey() == null ? fallbackKey : cipher.decrypt(row.getJevApiKey(), KEY_AAD);
		Key keySetting = new Key(row.getJevApiKey() != null || keyConfigured,
			row.getJevApiKey() != null ? Source.DATABASE : keySource, keyConfigured, keySource);
		Value<String> model = value(row.getJevModel(), properties.model(), properties.configuredModel() != null);
		Value<Long> timeout = value(row.getJevTimeoutSeconds() == null ? null : row.getJevTimeoutSeconds().longValue(),
			properties.timeout().getSeconds(), properties.configuredTimeout() != null);
		Value<Integer> limit = value(row.getToolCallsPerMinute(), configuredLimit == null ? 30 : configuredLimit, configuredLimit != null);
		return new Snapshot(key, model.value(), row.getJevTimeoutSeconds() == null ? properties.timeout() : Duration.ofSeconds(timeout.value()),
			limit.value(), new Settings(value(row.getEnabled(), false, false), keySetting, model, timeout, limit));
	}
	private static <T> Value<T> value(T db, T fallback, boolean configured) {
		Source source = configured ? Source.CONFIGURATION : Source.DEFAULT;
		return new Value<>(db == null ? fallback : db, db == null ? source : Source.DATABASE, fallback, source);
	}
}
