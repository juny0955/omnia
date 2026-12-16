package dev.junyoung.omnia.curation.internal.repository;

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

	public void update(UpdateSettingCommand command) {
		dsl.update(SETTING)
			.set(SETTING.ENABLED, command.enabled())
			.set(SETTING.LLM_MODEL_ID, command.llmModelId())
			.set(SETTING.AGENT_ID, command.agentId())
			.set(SETTING.CRON, command.cron())
			.set(SETTING.ZONE, command.zone())
			.set(SETTING.MAX_ITEMS_PER_RUN, command.maxItemsPerRun())
			.set(SETTING.ITEM_TIMEOUT_SECONDS, command.itemTimeoutSeconds())
			.set(SETTING.UPDATED_AT, DSL.currentOffsetDateTime())
			.execute();
	}
}
