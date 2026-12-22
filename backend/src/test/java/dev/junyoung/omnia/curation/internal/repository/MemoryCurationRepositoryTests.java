package dev.junyoung.omnia.curation.internal.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("메모리 큐레이션 저장소")
class MemoryCurationRepositoryTests {
	@Autowired MemorySettingRepository settings;
	@Autowired MemoryRunRepository runs;
	@Autowired JdbcClient jdbc;

	@Test
	@DisplayName("메모리 설정을 독립적으로 저장한다")
	void savesSettings() {
		UUID model = UUID.randomUUID();
		settings.update(new MemorySettingRepository.Setting(true, "0 0 * * * *", "UTC", model, 45, null));
		assertThat(settings.get().modelId()).isEqualTo(model);
		assertThat(settings.get().timeoutSeconds()).isEqualTo(45);
	}

	@Test
	@DisplayName("단계별 결과와 종료를 기록하고 종료된 실행은 바꾸지 않는다")
	void recordsStages() {
		UUID id = runs.start("MANUAL", null, UUID.randomUUID(), 60);
		assertThat(runs.learning(id, "FAILED", "{\"failed\":1}", "모델 오류")).isTrue();
		assertThat(runs.maintenance(id, "SUCCEEDED", "{}", null)).isTrue();
		assertThat(runs.finish(id, "FAILED", "학습 실패")).isTrue();
		assertThat(runs.learning(id, "SUCCEEDED", "{}", null)).isFalse();
		assertThat(runs.find(id)).get().satisfies(run -> {
			assertThat(run.learningError()).isEqualTo("모델 오류");
			assertThat(run.maintenanceStatus()).isEqualTo("SUCCEEDED");
		});
	}

	@Test
	@DisplayName("실행 중복과 같은 예약 시각을 막는다")
	void preventsDuplicateRuns() {
		OffsetDateTime scheduled = OffsetDateTime.now();
		UUID id = runs.start("SCHEDULE", scheduled, UUID.randomUUID(), 60);
		String insert = """
			INSERT INTO curation.memory_run (trigger_type, scheduled_at, timeout_seconds, status)
			VALUES ('SCHEDULE', ?, 60, 'RUNNING') ON CONFLICT DO NOTHING
			""";
		assertThat(jdbc.sql(insert).param(scheduled.plusMinutes(1)).update()).isZero();
		runs.finish(id, "SUCCEEDED", null);
		assertThat(jdbc.sql(insert).param(scheduled).update()).isZero();
		assertThat(jdbc.sql(insert).param(scheduled.plusMinutes(1)).update()).isEqualTo(1);
	}

	@Test
	@DisplayName("시간이 지난 실행만 실패로 복구한다")
	void failsExpiredRuns() {
		UUID id = runs.start("SCHEDULE", OffsetDateTime.now(), UUID.randomUUID(), 60);
		jdbc.sql("UPDATE curation.memory_run SET started_at = now() - interval '61 seconds' WHERE id = ?").param(id).update();
		assertThat(runs.failExpired()).isEqualTo(1);
		assertThat(runs.find(id)).get().extracting(r -> r.status()).isEqualTo("FAILED");
	}
}
