package dev.junyoung.omnia.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import dev.junyoung.omnia.decision.internal.settings.DecisionSettingsService;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.decision.internal.jev.JevAdapter;
import dev.junyoung.omnia.decision.internal.jev.JevResult;

// 호출자 트랜잭션과 따로 커밋하는지 보려면 테스트도 트랜잭션 밖에서 돌아야 하므로, 만든 행은 직접 지운다.
@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@DisplayName("판단 모듈 통합")
class DecisionsIntegrationTests {

	@MockitoSpyBean DecisionSettingsService settings;
	@BeforeEach void enableDecision() { org.mockito.Mockito.doReturn(true).when(settings).enabled(); }

	@MockitoBean
	dev.junyoung.omnia.crypto.SecretCipher cipher;

	@Autowired
	Decisions decisions;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	TransactionTemplate tx;

	@MockitoBean
	JevAdapter jev;

	private final String purpose = "test." + UUID.randomUUID();
	private final BooleanQuestion question = new BooleanQuestion("가치가 있는가?");

	@AfterEach
	void cleanUp() {
		jdbc.sql("DELETE FROM decision.history WHERE purpose = ?").param(purpose).update();
	}

	private String statuses() {
		return jdbc.sql("SELECT string_agg(status, ',' ORDER BY created_at) FROM decision.history WHERE purpose = ?")
			.param(purpose).query(String.class).single();
	}

	@Test
	@DisplayName("판단 결과와 이력이 함께 남는다")
	void recordsHistory() {
		when(jev.evaluate(question, "본문")).thenReturn(new JevResult<>(new BooleanDecision(0.8), "jev-1.14.0", 10, 2));

		BooleanDecision decision = decisions.decide(new Policy<>(purpose, question), "본문", UUID.randomUUID());

		assertThat(decision.probability()).isEqualTo(0.8);
		assertThat(statuses()).isEqualTo("SUCCEEDED");
	}

	@Test
	@DisplayName("호출한 쪽이 롤백돼도 성공과 실패 이력이 모두 남는다")
	void historySurvivesCallerRollback() {
		when(jev.evaluate(question, "성공")).thenReturn(new JevResult<>(new BooleanDecision(0.8), "m", 1, 1));
		when(jev.evaluate(question, "실패")).thenThrow(new DecisionUnavailableException("Jev 호출에 실패했다", null));

		assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
			decisions.decide(new Policy<>(purpose, question), "성공", null);
			try {
				decisions.decide(new Policy<>(purpose, question), "실패", null);
			} catch (DecisionUnavailableException ignored) {
				// 이력만 확인한다.
			}
			throw new IllegalStateException("호출자 실패");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(statuses()).isEqualTo("SUCCEEDED,FAILED");
	}
}
