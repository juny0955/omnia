package dev.junyoung.omnia.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.memory.learning.LearningDecision;
import dev.junyoung.omnia.memory.learning.LearningModel;
import dev.junyoung.omnia.memory.learning.MemoryLearning;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("경험 학습")
class LearningServiceTests {
	@Autowired MemoryService memory;
	@Autowired ProposalService proposals;
	@Autowired MemoryLearning learning;
	@Autowired JdbcClient jdbc;

	private UUID observe(String type, String text, UUID task) {
		return memory.observe(new ExperienceView(null, type, "작업", text, null, null, task, null));
	}
	private LearningModel finding(String action, List<Integer> refs, Integer rule, boolean explicit) {
		return input -> new LearningDecision(List.of(new LearningDecision.Finding(action, refs, "규칙", "항상 확인한다", rule, explicit, "근거")));
	}
	private ExperienceListItem item(UUID id) {
		return memory.experiences().stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
	}
	@Test
	@DisplayName("작업 없는 정정도 분석하고 기준 미달 사유를 남긴다")
	void analyzesCorrectionWithoutTask() {
		UUID id = observe("CORRECTION", "정정", null);
		AtomicInteger calls = new AtomicInteger();
		learning.analyze(input -> { calls.incrementAndGet(); return finding("NEW", List.of(0), null, false).decide(input); });
		assertThat(calls).hasValue(1);
		assertThat(item(id).status()).isEqualTo("DEFERRED");
		assertThat(item(id).reason()).isNotBlank();
	}
	@Test
	@DisplayName("새 제안은 근거를 가지며 승인 전에는 검색되지 않는다")
	void proposesAndAttaches() {
		UUID first = observe("PREFERENCE", "선호", null);
		learning.analyze(finding("NEW", List.of(0), null, true));
		ProposalView p = proposals.pending().getFirst();
		assertThat(p.action()).isEqualTo("CREATE");
		assertThat(proposals.get(p.id()).evidence()).extracting(ExperienceView::id).containsExactly(first);
		assertThat(item(first).status()).isEqualTo("DONE");
		assertThat(memory.search(new MemoryAudience(null, null, null), "항상 확인한다")).isEmpty();
		UUID second = observe("CORRECTION", "또 다른 근거", null);
		learning.analyze(finding("SUPPORT", List.of(0), 0, false));
		assertThat(proposals.get(p.id()).evidence()).extracting(ExperienceView::id).containsExactlyInAnyOrder(first, second);
		assertThat(item(second).status()).isEqualTo("DONE");
	}
	@Test
	@DisplayName("중복과 수동 연결 경험은 모델에서 제외한다")
	void excludesDuplicatesAndManualEvidence() {
		UUID a = observe("PREFERENCE", "중복", null);
		UUID b = observe("PREFERENCE", "중복", null);
		UUID manual = observe("CORRECTION", "수동", null);
		proposals.propose(new MemoryDraft("수동", "수동 규칙", "GLOBAL", null), List.of(manual), true);
		learning.analyze(input -> { assertThat(input.experiences()).hasSize(1); return finding("NEW", List.of(0), null, true).decide(input); });
		assertThat(List.of(item(a).status(), item(b).status())).containsExactlyInAnyOrder("DONE", "EXCLUDED");
		assertThat(item(manual).status()).isEqualTo("EXCLUDED");
		assertThat(item(manual).reason()).isNotBlank();
	}
	@Test
	@DisplayName("이미 처리한 경험과 같은 내용은 모델에 다시 보내지 않는다")
	void excludesPreviouslyProcessedDuplicate() {
		observe("PREFERENCE", "이미 처리", null);
		learning.analyze(finding("NEW", List.of(0), null, true));
		UUID duplicate = observe("PREFERENCE", "이미 처리", null);
		learning.analyze(input -> { throw new AssertionError("중복을 모델에 보냈다"); });
		assertThat(item(duplicate).status()).isEqualTo("EXCLUDED");
		assertThat(item(duplicate).reason()).isNotBlank();
	}
	@Test
	@DisplayName("모델 오류와 잘못된 출력은 실패로 기록하고 재시도한다")
	void retriesFailures() {
		UUID id = observe("PREFERENCE", "재시도", null);
		learning.analyze(input -> { throw new IllegalStateException(); });
		assertThat(item(id).status()).isEqualTo("FAILED");
		assertThat(item(id).reason()).isNotBlank();
		learning.analyze(finding("NEW", List.of(9), null, true));
		assertThat(item(id).status()).isEqualTo("FAILED");
		learning.analyze(input -> new LearningDecision(List.of(new LearningDecision.Finding(
			"NEW", List.of(0), "제목", "api_key=abcd1234", null, true, "근거"))));
		assertThat(item(id).status()).isEqualTo("FAILED");
		learning.analyze(finding("NEW", List.of(0), null, true));
		assertThat(item(id).status()).isEqualTo("DONE");
	}
	@Test
	@DisplayName("기존 규칙과 충돌하면 승인 대기 중지 제안을 만든다")
	void proposesSuspensionForConflict() {
		ProposalView original = proposals.propose(new MemoryDraft("기존", "기존 내용", "GLOBAL", null), List.of(), true);
		proposals.decide(original.id(), original.version(), "APPROVE");
		UUID experience = observe("CORRECTION", "충돌", null);
		learning.analyze(finding("CONFLICT", List.of(0), 0, false));
		ProposalView pending = proposals.pending().getFirst();
		assertThat(pending.action()).isEqualTo("SUSPEND");
		assertThat(proposals.get(pending.id()).evidence()).extracting(ExperienceView::id).containsExactly(experience);
		assertThat(memory.search(new MemoryAudience(null, null, null), "기존 내용")).hasSize(1);
	}
	@Test
	@DisplayName("승인된 제안에는 근거를 추가하지 않는다")
	void rejectsEvidenceAfterDecision() {
		UUID id = observe("PREFERENCE", "근거", null);
		ProposalView p = proposals.propose(new MemoryDraft("제목", "내용", "GLOBAL", null), List.of(), true);
		proposals.decide(p.id(), p.version(), "REJECT");
		assertThatThrownBy(() -> proposals.attachEvidence(p.id(), List.of(id)))
			.isInstanceOf(java.util.ConcurrentModificationException.class);
		assertThat(proposals.get(p.id()).evidence()).isEmpty();
	}
}
