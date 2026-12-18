package dev.junyoung.omnia.curation.internal.repository;
import dev.junyoung.omnia.curation.internal.service.TuningSnapshot;

import static dev.junyoung.omnia.curation.internal.persistence.jooq.Tables.SETTING;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.curation.administration.CurationSetting;
import dev.junyoung.omnia.curation.administration.UpdateSettingCommand;
import lombok.RequiredArgsConstructor;

/** 설정은 마이그레이션이 만든 단일 행이다. */
@Repository
@RequiredArgsConstructor
public class SettingRepository {

	private final DSLContext dsl;

	public CurationSetting get() {
		return dsl.selectFrom(SETTING)
			.fetchSingle(r -> new CurationSetting(r.getEnabled(), r.getLlmModelId(), r.getAgentId(), r.getCron(),
				r.getZone(), r.getMaxItemsPerRun(), r.getItemTimeoutSeconds(), r.getUpdatedAt()));
	}

	public TuningSnapshot getTuning() {
		return dsl.selectFrom(SETTING).fetchSingle(r -> new TuningSnapshot(
			r.getDecisionEnabled(), r.getRejectBelow(), r.getDomainThreshold(), r.getProjectThreshold(),
			r.getMaxConsecutiveFailures(), r.getMaxChanges()));
	}

	public void updateTuning(java.util.Map<String, Object> values, java.util.Set<String> clear) {
		var update = dsl.update(SETTING).set(SETTING.UPDATED_AT, DSL.currentOffsetDateTime());
		for (String name : java.util.stream.Stream.concat(values.keySet().stream(), clear.stream()).toList()) {
			Object value = values.get(name);
			switch (name) {
				case "decisionEnabled" -> update.set(SETTING.DECISION_ENABLED, (Boolean) value);
				case "rejectBelow" -> update.set(SETTING.REJECT_BELOW, (Double) value);
				case "domainThreshold" -> update.set(SETTING.DOMAIN_THRESHOLD, (Double) value);
				case "projectThreshold" -> update.set(SETTING.PROJECT_THRESHOLD, (Double) value);
				case "maxConsecutiveFailures" -> update.set(SETTING.MAX_CONSECUTIVE_FAILURES, (Integer) value);
				case "maxChanges" -> update.set(SETTING.MAX_CHANGES, (Integer) value);
				default -> throw new IllegalArgumentException("알 수 없는 설정: " + name);
			}
		}
		update.execute();
	}

	public void update(UpdateSettingCommand command) {
		dsl.update(SETTING)
			.set(SETTING.ENABLED, command.enabled())
			.set(SETTING.LLM_MODEL_ID, command.llmModelId())
			.set(SETTING.AGENT_ID, command.agentId())
			.set(SETTING.CRON, command.cron())
			.set(SETTING.ZONE, DSL.coalesce(DSL.val(command.zone(), SETTING.ZONE), SETTING.ZONE))
			.set(SETTING.MAX_ITEMS_PER_RUN, command.maxItemsPerRun())
			.set(SETTING.ITEM_TIMEOUT_SECONDS, command.itemTimeoutSeconds())
			.set(SETTING.UPDATED_AT, DSL.currentOffsetDateTime())
			.execute();
	}
}
