package dev.junyoung.omnia.runtime.internal.repository;

import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.PROFILE;
import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.SCHEDULE;
import static dev.junyoung.omnia.runtime.internal.persistence.jooq.Tables.TRIGGER;

import java.util.List;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.runtime.internal.model.ScheduledTrigger;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ScheduleRepository {

	private final DSLContext dsl;

	/** 트리거와 프로필이 모두 활성인 스케줄만 돌려준다. */
	public List<ScheduledTrigger> findEnabled() {
		return dsl.select(TRIGGER.ID, TRIGGER.PROFILE_ID, SCHEDULE.CRON, SCHEDULE.ZONE)
			.from(TRIGGER)
			.join(SCHEDULE).on(SCHEDULE.TRIGGER_ID.eq(TRIGGER.ID))
			.join(PROFILE).on(PROFILE.ID.eq(TRIGGER.PROFILE_ID))
			.where(TRIGGER.ENABLED.isTrue().and(PROFILE.ENABLED.isTrue()))
			.fetch(r -> new ScheduledTrigger(r.value1(), r.value2(), r.value3(), r.value4()));
	}
}
