package dev.junyoung.omnia.llm.administration;

import java.util.Set;

public interface LlmSettingsAdministration {

	Settings get();

	void update(Integer timeoutSeconds, Integer maxRetries, Set<String> clear);

	enum Source { DATABASE, CONFIGURATION, DEFAULT }

	record Value(int value, Source source, int fallbackValue, Source fallbackSource) { }

	record Settings(Value timeoutSeconds, Value maxRetries) { }
}
