package dev.junyoung.omnia.runtime.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.runtime.internal.model.ItemOutcome;
import dev.junyoung.omnia.runtime.internal.model.ItemRecord;
import dev.junyoung.omnia.runtime.internal.model.RunStart;
import dev.junyoung.omnia.runtime.internal.model.RunStatus;
import dev.junyoung.omnia.runtime.internal.model.TriggerType;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.ALL_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("실행 이력 기록")
class RunRecorderTests {

	@Autowired
	RunRecorder recorder;

	@Autowired
	JdbcClient jdbc;

	private RunStart start() {
		return new RunStart(UUID.randomUUID(), UUID.randomUUID(), null, "CURATOR", TriggerType.MANUAL,
			UUID.randomUUID(), "deepseek-v4.1-flash", UUID.randomUUID(), 3);
	}

	private Map<String, Object> run(UUID id) {
		return jdbc.sql("SELECT * FROM runtime.run WHERE id = ?").param(id).query().singleRow();
	}

	@Test
	@DisplayName("시작하면 RUNNING으로 기록하고 모델·프롬프트 값을 남긴다")
	void startRecordsRunning() {
		RunStart start = start();

		UUID id = recorder.start(start);

		Map<String, Object> row = run(id);
		assertThat(row.get("status")).isEqualTo("RUNNING");
		assertThat(row.get("finished_at")).isNull();
		assertThat(row.get("kind")).isEqualTo("CURATOR");
		assertThat(row.get("trigger_type")).isEqualTo("MANUAL");
		assertThat(row.get("model")).isEqualTo("deepseek-v4.1-flash");
		assertThat(row.get("prompt_version")).isEqualTo(3);
		assertThat(row.get("llm_model_id")).isEqualTo(start.llmModelId());
		assertThat(row.get("prompt_asset_id")).isEqualTo(start.promptAssetId());
	}

	@Test
	@DisplayName("트리거 ID를 기록하고 수동 실행은 비워 둔다")
	void startRecordsTrigger() {
		UUID triggerId = UUID.randomUUID();

		UUID scheduled = recorder.start(new RunStart(UUID.randomUUID(), UUID.randomUUID(), triggerId, "CURATOR",
			TriggerType.SCHEDULE, null, null, null, null));
		UUID manual = recorder.start(start());

		assertThat(run(scheduled).get("trigger_id")).isEqualTo(triggerId);
		assertThat(run(manual).get("trigger_id")).isNull();
	}

	@Test
	@DisplayName("설정을 읽기 전에 끝나는 실행은 모델·프롬프트 값 없이 기록한다")
	void startWithoutConfig() {
		UUID id = recorder.start(new RunStart(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "CURATOR",
			TriggerType.SCHEDULE, null, null,
			null, null));

		assertThat(run(id).get("llm_model_id")).isNull();
		assertThat(run(id).get("prompt_version")).isNull();
	}

	@Test
	@DisplayName("종료하면 상태·종료 시각·오류 메시지를 기록한다")
	void finishRecordsStatus() {
		UUID id = recorder.start(start());

		boolean finished = recorder.finish(id, RunStatus.FAILED, "실패 사유");

		assertThat(finished).isTrue();
		Map<String, Object> row = run(id);
		assertThat(row.get("status")).isEqualTo("FAILED");
		assertThat(row.get("finished_at")).isNotNull();
		assertThat(row.get("error_message")).isEqualTo("실패 사유");
	}

	@Test
	@DisplayName("이미 끝난 실행은 다시 종료하지 않는다")
	void finishOnlyOnce() {
		UUID id = recorder.start(start());
		recorder.finish(id, RunStatus.SUCCEEDED, null);

		boolean again = recorder.finish(id, RunStatus.FAILED, "늦은 실패");

		assertThat(again).isFalse();
		assertThat(run(id).get("status")).isEqualTo("SUCCEEDED");
	}

	@Test
	@DisplayName("RUNNING으로는 종료할 수 없다")
	void cannotFinishAsRunning() {
		UUID id = recorder.start(start());

		assertThatThrownBy(() -> recorder.finish(id, RunStatus.RUNNING, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("항목을 기록한다")
	void recordItem() {
		UUID id = recorder.start(start());
		UUID subject = UUID.randomUUID();
		Instant startedAt = Instant.now();

		recorder.recordItem(id, new ItemRecord("INBOX_ITEM", subject, ItemOutcome.SUCCEEDED, "PROMOTED", null,
			startedAt, startedAt.plusSeconds(2), 120, 45));

		Map<String, Object> row = jdbc.sql("SELECT * FROM runtime.run_item WHERE run_id = ?").param(id).query()
			.singleRow();
		assertThat(row.get("subject_type")).isEqualTo("INBOX_ITEM");
		assertThat(row.get("subject_id")).isEqualTo(subject);
		assertThat(row.get("outcome")).isEqualTo("SUCCEEDED");
		assertThat(row.get("result")).isEqualTo("PROMOTED");
		assertThat(row.get("input_tokens")).isEqualTo(120);
		assertThat(row.get("output_tokens")).isEqualTo(45);
	}

	@Test
	@DisplayName("남아 있는 RUNNING은 ABORTED로 정리하고 끝난 실행은 건드리지 않는다")
	void abortInterrupted() {
		UUID running = recorder.start(start());
		UUID done = recorder.start(start());
		recorder.finish(done, RunStatus.SUCCEEDED, null);

		int aborted = recorder.abortInterrupted();

		assertThat(aborted).isGreaterThanOrEqualTo(1);
		Map<String, Object> row = run(running);
		assertThat(row.get("status")).isEqualTo("ABORTED");
		assertThat(row.get("finished_at")).isNotNull();
		assertThat(row.get("error_message")).isEqualTo(RunRecorder.ABORT_MESSAGE);
		assertThat(run(done).get("status")).isEqualTo("SUCCEEDED");
	}

	@Test
	@DisplayName("실행 중인 실행에 모델 식별자와 프롬프트 버전을 남긴다")
	void recordsModelAndPromptVersion() {
		UUID id = recorder.start(new RunStart(UUID.randomUUID(), UUID.randomUUID(), null, "CURATOR",
			TriggerType.MANUAL, null, null, null, null));

		assertThat(recorder.recordModel(id, "deepseek-chat")).isTrue();
		assertThat(recorder.recordPromptVersion(id, 7)).isTrue();

		assertThat(run(id).get("model")).isEqualTo("deepseek-chat");
		assertThat(run(id).get("prompt_version")).isEqualTo(7);
	}

	@Test
	@DisplayName("이미 끝난 실행은 모델과 프롬프트 버전을 바꾸지 않는다")
	void doesNotRecordAfterFinish() {
		UUID id = recorder.start(start());
		recorder.finish(id, RunStatus.SUCCEEDED, null);

		assertThat(recorder.recordModel(id, "other")).isFalse();
		assertThat(recorder.recordPromptVersion(id, 9)).isFalse();

		assertThat(run(id).get("model")).isEqualTo("deepseek-v4.1-flash");
		assertThat(run(id).get("prompt_version")).isEqualTo(3);
	}
}
