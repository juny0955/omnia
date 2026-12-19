package dev.junyoung.omnia.curation.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.history.CurationRunDetail;
import dev.junyoung.omnia.curation.history.CurationRunHistory;
import dev.junyoung.omnia.curation.history.CurationRunNotFoundException;
import dev.junyoung.omnia.curation.history.CurationRunQuery;
import dev.junyoung.omnia.curation.internal.model.ItemOutcome;
import dev.junyoung.omnia.curation.internal.model.ItemRecord;
import dev.junyoung.omnia.curation.internal.model.RunStart;
import dev.junyoung.omnia.curation.internal.model.RunStatus;
import dev.junyoung.omnia.curation.internal.model.TriggerType;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("큐레이션 실행 이력")
class CurationRunRecorderTests {

	@Autowired
	CurationRunRecorder recorder;

	@Autowired
	CurationRunHistory history;

	@Autowired
	JdbcClient jdbc;

	private RunStart start() {
		return new RunStart(TriggerType.MANUAL, UUID.randomUUID(), UUID.randomUUID());
	}

	private Map<String, Object> run(UUID id) {
		return jdbc.sql("SELECT * FROM curation.run WHERE id = ?").param(id).query().singleRow();
	}

	@Test
	@DisplayName("시작하면 RUNNING으로 기록하고 처리자와 모델 id를 남긴다")
	void startRecordsRunning() {
		RunStart start = start();

		UUID id = recorder.start(start);

		Map<String, Object> row = run(id);
		assertThat(row.get("status")).isEqualTo("RUNNING");
		assertThat(row.get("finished_at")).isNull();
		assertThat(row.get("trigger_type")).isEqualTo("MANUAL");
		assertThat(row.get("agent_id")).isEqualTo(start.agentId());
		assertThat(row.get("llm_model_id")).isEqualTo(start.llmModelId());
		assertThat(row.get("model")).isNull();
	}

	@Test
	@DisplayName("종료하면 상태와 사유를 남기고 끝난 실행은 다시 종료하지 않는다")
	void finishOnce() {
		UUID id = recorder.start(start());

		assertThat(recorder.finish(id, RunStatus.SKIPPED, "꺼져 있습니다")).isTrue();
		assertThat(recorder.finish(id, RunStatus.FAILED, "다시")).isFalse();

		Map<String, Object> row = run(id);
		assertThat(row.get("status")).isEqualTo("SKIPPED");
		assertThat(row.get("error_message")).isEqualTo("꺼져 있습니다");
		assertThat(row.get("finished_at")).isNotNull();
	}

	@Test
	@DisplayName("RUNNING으로는 종료할 수 없다")
	void cannotFinishAsRunning() {
		UUID id = recorder.start(start());

		assertThatThrownBy(() -> recorder.finish(id, RunStatus.RUNNING, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("실행 중인 실행에 모델을 남기고 끝난 실행은 바꾸지 않는다")
	void recordsModelWhileRunning() {
		UUID id = recorder.start(start());

		assertThat(recorder.recordModel(id, "deepseek-chat")).isTrue();
		recorder.finish(id, RunStatus.SUCCEEDED, null);
		assertThat(recorder.recordModel(id, "other")).isFalse();

		assertThat(run(id).get("model")).isEqualTo("deepseek-chat");
	}

	@Test
	@DisplayName("남아 있는 RUNNING은 ABORTED로 정리하고 끝난 실행은 건드리지 않는다")
	void abortInterrupted() {
		UUID running = recorder.start(start());
		UUID done = recorder.start(start());
		recorder.finish(done, RunStatus.SUCCEEDED, null);

		int aborted = recorder.abortInterrupted();

		assertThat(aborted).isGreaterThanOrEqualTo(1);
		assertThat(run(running).get("status")).isEqualTo("ABORTED");
		assertThat(run(running).get("finished_at")).isNotNull();
		assertThat(run(running).get("error_message")).isEqualTo(CurationRunRecorder.ABORT_MESSAGE);
		assertThat(run(done).get("status")).isEqualTo("SUCCEEDED");
	}

	@Test
	@DisplayName("항목을 기록하고 시작·종료 시각 제약을 지킨다")
	void recordsItem() {
		UUID id = recorder.start(start());
		UUID inbox = UUID.randomUUID();
		Instant startedAt = Instant.now();

		recorder.recordItem(id, new ItemRecord(inbox, ItemOutcome.SUCCEEDED, "COMPLETED", null, startedAt,
			startedAt.plusSeconds(2), 120, 45));

		Map<String, Object> row = jdbc.sql("SELECT * FROM curation.run_item WHERE run_id = ?").param(id).query()
			.singleRow();
		assertThat(row.get("inbox_id")).isEqualTo(inbox);
		assertThat(row.get("outcome")).isEqualTo("SUCCEEDED");
		assertThat(row.get("result")).isEqualTo("COMPLETED");
		assertThat(row.get("input_tokens")).isEqualTo(120);
		assertThat(row.get("output_tokens")).isEqualTo(45);
	}

	@Test
	@DisplayName("쓴 지침 버전을 남기고 기본 지침이면 버전이 비어 있다")
	void recordsInstruction() {
		UUID id = recorder.start(start());
		UUID defaultRun = recorder.start(start());

		recorder.recordInstruction(id, InstructionDomain.KNOWLEDGE, 3);
		recorder.recordInstruction(defaultRun, InstructionDomain.KNOWLEDGE, null);

		CurationRunDetail used = history.get(id);
		assertThat(used.instructions()).singleElement().satisfies(i -> {
			assertThat(i.domain()).isEqualTo("KNOWLEDGE");
			assertThat(i.version()).isEqualTo(3);
		});
		assertThat(history.get(defaultRun).instructions()).singleElement()
			.satisfies(i -> assertThat(i.version()).isNull());
	}

	@Test
	@DisplayName("이력 상세에는 항목과 토큰 합계가 있고 목록은 상태로 거른다")
	void historyDetailAndList() {
		UUID id = recorder.start(start());
		Instant now = Instant.now();
		recorder.recordItem(id, new ItemRecord(UUID.randomUUID(), ItemOutcome.SUCCEEDED, "COMPLETED", null, now, now,
			10, 4));
		recorder.recordItem(id, new ItemRecord(UUID.randomUUID(), ItemOutcome.FAILED, "PENDING", "오류", now, now,
			5, 1));
		recorder.finish(id, RunStatus.SUCCEEDED, null);

		CurationRunDetail detail = history.get(id);

		assertThat(detail.run().succeededItems()).isEqualTo(1);
		assertThat(detail.run().failedItems()).isEqualTo(1);
		assertThat(detail.run().inputTokens()).isEqualTo(15);
		assertThat(detail.run().outputTokens()).isEqualTo(5);
		assertThat(detail.items()).hasSize(2);
		assertThat(history.list(new CurationRunQuery("succeeded", null, null))).extracting("id").contains(id);
		assertThat(history.list(new CurationRunQuery("FAILED", null, null))).extracting("id").doesNotContain(id);
	}

	@Test
	@DisplayName("경험 분석을 저장하고 목록과 상세에서 조회하며 분석이 없으면 null이다")
	void recordsLearning() {
		UUID id = recorder.start(start());
		UUID empty = recorder.start(start());
		var report = new dev.junyoung.omnia.memory.learning.LearningReport(9, 1, 2, 3, 4, 5, 6);
		recorder.recordLearning(id, report);
		var expected = new dev.junyoung.omnia.curation.history.CurationRunLearning(9, 1, 2, 3, 4, 5, 6);
		assertThat(history.get(id).run().learning()).isEqualTo(expected);
		assertThat(history.get(empty).run().learning()).isNull();
		assertThat(history.list(new CurationRunQuery(null, null, null))).filteredOn(r -> r.id().equals(id))
			.singleElement().satisfies(r -> assertThat(r.learning()).isEqualTo(expected));
		assertThat(history.list(new CurationRunQuery(null, null, null))).filteredOn(r -> r.id().equals(empty))
			.singleElement().satisfies(r -> assertThat(r.learning()).isNull());
	}

	@Test
	@DisplayName("없는 실행 이력은 찾을 수 없고 잘못된 조건은 거부한다")
	void historyErrors() {
		assertThatThrownBy(() -> history.get(UUID.randomUUID())).isInstanceOf(CurationRunNotFoundException.class);
		assertThatThrownBy(() -> new CurationRunQuery("BOGUS", null, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CurationRunQuery(null, 0, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CurationRunQuery(null, null, -1)).isInstanceOf(IllegalArgumentException.class);
	}
}
