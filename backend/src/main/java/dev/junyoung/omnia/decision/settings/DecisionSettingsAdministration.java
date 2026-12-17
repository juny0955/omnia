package dev.junyoung.omnia.decision.settings;

import java.util.Map;

public interface DecisionSettingsAdministration {
	Settings get();
	void update(Map<String, Object> changes);

	enum Source { DATABASE, CONFIGURATION, DEFAULT }
	record Value<T>(T value, Source source, T fallbackValue, Source fallbackSource) { }
	record Key(boolean configured, Source source, boolean fallbackConfigured, Source fallbackSource) { }
	record Settings(Value<Boolean> enabled, Key jevApiKey, Value<String> jevModel, Value<Long> jevTimeoutSeconds,
		Value<Integer> toolCallsPerMinute) { }
}
