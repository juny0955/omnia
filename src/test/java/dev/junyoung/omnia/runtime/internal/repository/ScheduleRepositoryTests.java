package dev.junyoung.omnia.runtime.internal.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.runtime.internal.model.ScheduledTrigger;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("스케줄 트리거 조회")
class ScheduleRepositoryTests {

	@Autowired
	ScheduleRepository repository;

	@Autowired
	JdbcClient jdbc;

	private UUID profile(boolean enabled) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
			INSERT INTO runtime.profile (id, agent_id, name, kind, llm_model_id, prompt_asset_id, max_items_per_run,
			                             item_timeout_seconds, enabled)
			VALUES (?, ?, ?, 'CURATOR', ?, ?, 10, 60, ?)
			""")
			.params(id, UUID.randomUUID(), "p-" + id, UUID.randomUUID(), UUID.randomUUID(), enabled)
			.update();
		return id;
	}

	private UUID schedule(UUID profileId, boolean enabled, String cron) {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO runtime.trigger (id, profile_id, type, enabled) VALUES (?, ?, 'SCHEDULE', ?)")
			.params(id, profileId, enabled).update();
		jdbc.sql("INSERT INTO runtime.schedule (trigger_id, cron, zone) VALUES (?, ?, 'Asia/Seoul')")
			.params(id, cron).update();
		return id;
	}

	@Test
	@DisplayName("트리거와 프로필이 모두 활성인 스케줄만 조회한다")
	void findsOnlyEnabled() {
		UUID activeProfile = profile(true);
		UUID disabledProfile = profile(false);
		UUID active = schedule(activeProfile, true, "0 0 3 * * *");
		UUID disabledTrigger = schedule(activeProfile, false, "0 0 4 * * *");
		UUID underDisabledProfile = schedule(disabledProfile, true, "0 0 5 * * *");

		var found = repository.findEnabled();

		assertThat(found).extracting(ScheduledTrigger::triggerId)
			.contains(active)
			.doesNotContain(disabledTrigger, underDisabledProfile);
		assertThat(found).filteredOn(t -> t.triggerId().equals(active)).singleElement()
			.satisfies(t -> {
				assertThat(t.profileId()).isEqualTo(activeProfile);
				assertThat(t.cron()).isEqualTo("0 0 3 * * *");
				assertThat(t.zone()).isEqualTo("Asia/Seoul");
			});
	}
}
