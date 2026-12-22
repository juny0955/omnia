package dev.junyoung.omnia.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.memory.learning.LearningDecision;
import dev.junyoung.omnia.memory.learning.MemoryLearning;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("경험 학습 트랜잭션")
class LearningRollbackTests {
	@Autowired MemoryService memory;
	@Autowired ProposalService proposals;
	@Autowired MemoryLearning learning;
	@Autowired JdbcClient jdbc;

	@Test
	@DisplayName("두 번째 제안 저장이 실패하면 첫 제안과 경험 상태도 되돌린다")
	void rollsBackAllChanges() {
		UUID a = memory.observe(new ExperienceView(null, "PREFERENCE", "작업", "첫 선호", null, null, null, null));
		UUID b = memory.observe(new ExperienceView(null, "PREFERENCE", "작업", "둘째 선호", null, null, null, null));
		try {
			jdbc.sql("""
				CREATE OR REPLACE FUNCTION memory.fail_learning() RETURNS trigger AS $$
				BEGIN RAISE EXCEPTION 'learning failed'; END $$ LANGUAGE plpgsql""").update();
			jdbc.sql("""
				CREATE TRIGGER fail_learning BEFORE INSERT ON memory.proposal
				FOR EACH ROW WHEN (NEW.title = '오류') EXECUTE FUNCTION memory.fail_learning()""").update();
			assertThatThrownBy(() -> learning.analyze(input -> new LearningDecision(List.of(
				new LearningDecision.Finding("NEW", List.of(0), "정상", "항상 확인한다", null, true, "근거"),
				new LearningDecision.Finding("NEW", List.of(1), "오류", "유효한 내용", null, true, "근거")))))
				.hasMessageContaining("learning failed");
			assertThat(proposals.pending()).isEmpty();
			assertThat(memory.experiences()).filteredOn(e -> List.of(a, b).contains(e.id()))
				.extracting(ExperienceListItem::status).containsOnly("PENDING");
		} finally {
			jdbc.sql("DROP TRIGGER IF EXISTS fail_learning ON memory.proposal").update();
			jdbc.sql("DROP FUNCTION IF EXISTS memory.fail_learning()").update();
			jdbc.sql("DELETE FROM memory.experience WHERE id IN (:ids)").param("ids", List.of(a, b)).update();
		}
	}
}
