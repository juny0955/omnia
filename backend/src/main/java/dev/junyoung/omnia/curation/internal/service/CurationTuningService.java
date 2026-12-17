package dev.junyoung.omnia.curation.internal.service;

import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import dev.junyoung.omnia.curation.administration.CurationTuning;
import dev.junyoung.omnia.curation.administration.CurationTuning.SettingValue;
import dev.junyoung.omnia.curation.administration.UpdateTuningCommand;
import dev.junyoung.omnia.curation.internal.CurationProperties;
import dev.junyoung.omnia.curation.internal.DecisionProperties;
import dev.junyoung.omnia.curation.internal.repository.SettingRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CurationTuningService {
	private static final Set<String> FIELDS = Set.of("decisionEnabled", "rejectBelow", "domainThreshold",
		"projectThreshold", "maxConsecutiveFailures", "maxChanges");
	private final SettingRepository settings;
	private final DecisionProperties decision;
	private final CurationProperties curation;

	public CurationTuning get() {
		var db = settings.getTuning();
		return new CurationTuning(value(db.decisionEnabled(), decision.configuredEnabled(), decision.enabled()),
			value(db.rejectBelow(), decision.configuredRejectBelow(), decision.rejectBelow()),
			value(db.domainThreshold(), decision.configuredDomainThreshold(), decision.domainThreshold()),
			value(db.projectThreshold(), decision.configuredProjectThreshold(), decision.projectThreshold()),
			value(db.maxConsecutiveFailures(), curation.configuredMaxConsecutiveFailures(), curation.maxConsecutiveFailures()),
			value(db.maxChanges(), curation.configuredMaxChanges(), curation.maxChanges()));
	}

	public TuningSnapshot snapshot() {
		var t = get();
		return new TuningSnapshot(t.decisionEnabled().value(), t.rejectBelow().value(), t.domainThreshold().value(),
			t.projectThreshold().value(), t.maxConsecutiveFailures().value(), t.maxChanges().value());
	}

	public void update(UpdateTuningCommand command) {
		Map<String, Object> values = command.values();
		Set<String> clear = command.clear();
		if (!FIELDS.containsAll(values.keySet()) || !FIELDS.containsAll(clear) || clear.stream().anyMatch(values::containsKey))
			throw new IllegalArgumentException("알 수 없거나 중복된 설정");
		values.forEach((name, v) -> {
			switch (name) {
				case "decisionEnabled" -> { if (!(v instanceof Boolean)) throw new IllegalArgumentException(name); }
				case "rejectBelow", "domainThreshold", "projectThreshold" -> {
					if (!(v instanceof Double d) || !Double.isFinite(d) || d < 0 || d > 1 || (name.equals("rejectBelow") && d == 1))
						throw new IllegalArgumentException(name);
				}
				case "maxConsecutiveFailures", "maxChanges" -> {
					if (!(v instanceof Integer n) || n < 1 || n > 100) throw new IllegalArgumentException(name);
				}
				default -> throw new IllegalArgumentException(name);
			}
		});
		settings.updateTuning(values, clear);
	}

	private static <T> SettingValue<T> value(T db, T configured, T fallback) {
		String source = configured == null ? "DEFAULT" : "CONFIGURATION";
		return new SettingValue<>(db == null ? fallback : db, db == null ? source : "DATABASE", fallback, source);
	}
}
