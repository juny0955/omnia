package dev.junyoung.omnia.llm.internal.repository;

import static dev.junyoung.omnia.llm.internal.persistence.jooq.Tables.SETTING;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class LlmSettingsRepository {

	private final DSLContext dsl;

	public Settings get(boolean lock) {
		var query = dsl.select(SETTING.TIMEOUT_SECONDS, SETTING.MAX_RETRIES).from(SETTING)
			.where(SETTING.ID.eq(true));
		var row = lock ? query.forUpdate().fetchSingle() : query.fetchSingle();
		return new Settings(row.value1(), row.value2());
	}

	public void update(Integer timeout, Integer retries) {
		dsl.update(SETTING).set(SETTING.TIMEOUT_SECONDS, timeout).set(SETTING.MAX_RETRIES, retries)
			.set(SETTING.UPDATED_AT, DSL.currentOffsetDateTime()).where(SETTING.ID.eq(true)).execute();
	}

	public record Settings(Integer timeout, Integer retries) { }
}
