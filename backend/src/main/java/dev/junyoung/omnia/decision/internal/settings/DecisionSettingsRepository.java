package dev.junyoung.omnia.decision.internal.settings;

import static dev.junyoung.omnia.decision.internal.persistence.jooq.Tables.SETTING;

import java.time.OffsetDateTime;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.decision.internal.persistence.jooq.tables.records.SettingRecord;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class DecisionSettingsRepository {
	private final DSLContext dsl;

	public SettingRecord get() {
		return dsl.selectFrom(SETTING).where(SETTING.ID.eq(true)).fetchOne();
	}

	public SettingRecord lock() {
		return dsl.selectFrom(SETTING).where(SETTING.ID.eq(true)).forUpdate().fetchOne();
	}

	public void save(SettingRecord row) {
		row.setUpdatedAt(OffsetDateTime.now());
		row.update();
	}
}
