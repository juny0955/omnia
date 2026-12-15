package dev.junyoung.omnia.runtime.internal.repository;

import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.SCHEDULE;
import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.TRIGGER;

import java.util.List;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.runtime.administration.summary.TriggerSummary;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class TriggerRepository {

	private static final String SCHEDULE_TYPE = "SCHEDULE";

	private final DSLContext dsl;

	/** trigger와 schedule 행을 함께 만든다. 호출하는 쪽에서 같은 트랜잭션이어야 한다. */
	public UUID insertSchedule(UUID profileId, String cron, String zone, boolean enabled) {
		UUID id = dsl.insertInto(TRIGGER)
			.set(TRIGGER.PROFILE_ID, profileId)
			.set(TRIGGER.TYPE, SCHEDULE_TYPE)
			.set(TRIGGER.ENABLED, enabled)
			.returning(TRIGGER.ID)
			.fetchSingle()
			.getId();
		dsl.insertInto(SCHEDULE)
			.set(SCHEDULE.TRIGGER_ID, id)
			.set(SCHEDULE.CRON, cron)
			.set(SCHEDULE.ZONE, zone)
			.execute();
		return id;
	}

	public List<TriggerSummary> listByProfile(UUID profileId) {
		return dsl.select(TRIGGER.ID, TRIGGER.PROFILE_ID, TRIGGER.TYPE, TRIGGER.ENABLED, SCHEDULE.CRON,
				SCHEDULE.ZONE, TRIGGER.CREATED_AT, TRIGGER.UPDATED_AT)
			.from(TRIGGER)
			.join(SCHEDULE).on(SCHEDULE.TRIGGER_ID.eq(TRIGGER.ID))
			.where(TRIGGER.PROFILE_ID.eq(profileId))
			.orderBy(TRIGGER.CREATED_AT, TRIGGER.ID)
			.fetch(r -> new TriggerSummary(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
				r.value7(), r.value8()));
	}

	/** 바뀐 행이 없으면 false. */
	public boolean updateSchedule(UUID triggerId, String cron, String zone, boolean enabled) {
		boolean found = dsl.update(TRIGGER)
			.set(TRIGGER.ENABLED, enabled)
			.set(TRIGGER.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(TRIGGER.ID.eq(triggerId).and(TRIGGER.TYPE.eq(SCHEDULE_TYPE)))
			.execute() > 0;
		if (!found)
			return false;
		dsl.update(SCHEDULE)
			.set(SCHEDULE.CRON, cron)
			.set(SCHEDULE.ZONE, zone)
			.where(SCHEDULE.TRIGGER_ID.eq(triggerId))
			.execute();
		return true;
	}

	public boolean delete(UUID triggerId) {
		return dsl.deleteFrom(TRIGGER).where(TRIGGER.ID.eq(triggerId)).execute() > 0;
	}
}
