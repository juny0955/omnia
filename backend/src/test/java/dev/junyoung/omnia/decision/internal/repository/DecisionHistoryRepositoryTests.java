package dev.junyoung.omnia.decision.internal.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.decision.Subject;
import dev.junyoung.omnia.decision.internal.model.DecisionStatus;
import dev.junyoung.omnia.decision.internal.model.HistoryEntry;

// 호출자 트랜잭션과 따로 커밋하는지 보려면 테스트도 트랜잭션 밖에서 돌아야 하므로, 만든 행은 직접 지운다.
@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@DisplayName("판단 이력 저장소")
class DecisionHistoryRepositoryTests {

	@MockitoBean
	dev.junyoung.omnia.crypto.SecretCipher cipher;

	@Autowired
	DecisionHistoryRepository repository;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	TransactionTemplate tx;

	private final String purpose = "test." + UUID.randomUUID();

	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM decision.history WHERE purpose = ?").param(purpose).update();
	}

	private Map<String, Object> single() {
		return jdbc.sql("SELECT *, answer::text AS answer_text FROM decision.history WHERE purpose = ?")
			.param(purpose).query().singleRow();
	}

	private long count() {
		return jdbc.sql("SELECT count(*) FROM decision.history WHERE purpose = ?").param(purpose)
			.query(Long.class).single();
	}

	private HistoryEntry success() {
		return new HistoryEntry(purpose, UUID.randomUUID(), "jev-1.14.0", DecisionStatus.SUCCEEDED,
			Map.of("type", "boolean", "probability", 0.63), null, 120, 12, 250, null);
	}

	@Test
	@DisplayName("성공한 판단을 답과 사용량과 함께 저장한다")
	void storesSuccess() {
		HistoryEntry entry = success();

		repository.insert(entry);

		Map<String, Object> row = single();
		assertThat(row.get("agent_id")).isEqualTo(entry.agentId());
		assertThat(row.get("model")).isEqualTo("jev-1.14.0");
		assertThat(row.get("status")).isEqualTo("SUCCEEDED");
		assertThat((String) row.get("answer_text")).contains("\"type\"").contains("boolean").contains("0.63");
		assertThat(row.get("error_message")).isNull();
		assertThat(row.get("input_tokens")).isEqualTo(120);
		assertThat(row.get("output_tokens")).isEqualTo(12);
		assertThat(row.get("duration_ms")).isEqualTo(250);
		assertThat(row.get("created_at")).isNotNull();
	}

	@Test
	@DisplayName("실패한 판단은 에이전트와 모델 없이도 저장한다")
	void storesFailure() {
		repository.insert(new HistoryEntry(purpose, null, null, DecisionStatus.FAILED, null, "Jev 호출에 실패했다",
			null, null, 30, null));

		Map<String, Object> row = single();
		assertThat(row.get("agent_id")).isNull();
		assertThat(row.get("model")).isNull();
		assertThat(row.get("status")).isEqualTo("FAILED");
		assertThat(row.get("answer")).isNull();
		assertThat(row.get("error_message")).isEqualTo("Jev 호출에 실패했다");
	}

	@Test
	@DisplayName("판단 대상이 있으면 종류와 id를 저장하고 없으면 비운다")
	void storesSubject() {
		UUID id = UUID.randomUUID();
		repository.insert(new HistoryEntry(purpose, null, "m", DecisionStatus.SUCCEEDED, Map.of("type", "boolean"),
			null, 1, 1, 10, new Subject("inbox", id)));
		repository.insert(success());

		var rows = jdbc.sql("SELECT subject_type, subject_id FROM decision.history WHERE purpose = ? "
			+ "ORDER BY subject_type NULLS LAST").param(purpose).query().listOfRows();
		assertThat(rows.get(0).get("subject_type")).isEqualTo("inbox");
		assertThat(rows.get(0).get("subject_id")).isEqualTo(id);
		assertThat(rows.get(1).get("subject_type")).isNull();
		assertThat(rows.get(1).get("subject_id")).isNull();
	}

	@Test
	@DisplayName("성공인데 답이 없거나 실패인데 사유가 없으면 DB가 거부한다")
	void rejectsInconsistentRows() {
		assertThatThrownBy(() -> repository.insert(new HistoryEntry(purpose, null, "m", DecisionStatus.SUCCEEDED, null,
			null, 1, 1, 10, null))).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> repository.insert(new HistoryEntry(purpose, null, null, DecisionStatus.FAILED, null,
			null, null, null, 10, null))).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> repository.insert(new HistoryEntry(" ", null, "m", DecisionStatus.SUCCEEDED,
			Map.of("type", "boolean"), null, 1, 1, 10, null))).isInstanceOf(DataAccessException.class);

		assertThat(count()).isZero();
	}

	@Test
	@DisplayName("호출자의 트랜잭션이 롤백돼도 이력은 남는다")
	void survivesCallerRollback() {
		assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
			repository.insert(success());
			throw new IllegalStateException("호출자 실패");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(count()).isEqualTo(1);
	}
}
