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
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.memory.feedback.FeedbackCommand;
import dev.junyoung.omnia.memory.feedback.FeedbackOutcome;
import dev.junyoung.omnia.memory.feedback.FeedbackReceipt;
import dev.junyoung.omnia.memory.feedback.MemoryFeedback;
import dev.junyoung.omnia.memory.learning.LearningDecision;
import dev.junyoung.omnia.memory.learning.LearningDecision.Finding;
import dev.junyoung.omnia.memory.learning.LearningInput;
import dev.junyoung.omnia.memory.learning.LearningModel;
import dev.junyoung.omnia.memory.learning.LearningReport;
import dev.junyoung.omnia.memory.learning.MemoryLearning;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("메모리 피드백과 학습")
class MemoryFeedbackLearningTests {

	@Autowired
	MemoryService memories;

	@Autowired
	MemoryFeedback feedback;

	@Autowired
	MemoryLearning learning;

	UUID agent = UUID.randomUUID();
	MemoryAudience audience = new MemoryAudience(agent, null, null);

	private UUID experience(String type, String observation) {
		return memories.observe(new ExperienceView(null, type, "상황", observation, "피드백", null, null, null));
	}

	private MemoryView active(String scope, String scopeKey) {
		UUID evidence = experience("PREFERENCE", "근거 " + UUID.randomUUID());
		MemoryView candidate = memories.propose(new MemoryDraft("규칙", "본문 " + UUID.randomUUID(), scope, scopeKey), List.of(evidence));
		return memories.change(candidate.id(), candidate.version(), "APPROVE", null);
	}

	private FeedbackCommand command(MemoryView memory, int version, FeedbackOutcome outcome, UUID task) {
		return new FeedbackCommand(memory.id(), version, outcome, "사유", task, null);
	}

	@Test
	@DisplayName("같은 작업의 재전송은 한 번만 기록하고 먼저 기록한 것을 돌려준다")
	void deduplicatesResend() {
		MemoryView memory = active("GLOBAL", null);
		UUID task = UUID.randomUUID();

		FeedbackReceipt first = feedback.submitByAgent(agent, audience, command(memory, memory.version(), FeedbackOutcome.HELPFUL, task));
		FeedbackReceipt again = feedback.submitByAgent(agent, audience, command(memory, memory.version(), FeedbackOutcome.INCORRECT, task));

		assertThat(first.duplicate()).isFalse();
		assertThat(again.duplicate()).isTrue();
		assertThat(again.id()).isEqualTo(first.id());
		assertThat(again.outcome()).isEqualTo(FeedbackOutcome.HELPFUL);
		assertThat(feedback.list(memory.id())).hasSize(1);
	}

	@Test
	@DisplayName("사용자 직접 평가와 에이전트 보고는 같은 작업이라도 따로 기록하고 구분한다")
	void separatesUserAndAgent() {
		MemoryView memory = active("GLOBAL", null);
		UUID task = UUID.randomUUID();

		feedback.submitByAgent(agent, audience, command(memory, memory.version(), FeedbackOutcome.HELPFUL, task));
		feedback.submitByUser(command(memory, memory.version(), FeedbackOutcome.INCORRECT, task));

		assertThat(feedback.list(memory.id())).extracting("submitterType", "source")
			.containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple("AGENT", "MCP"), org.assertj.core.groups.Tuple.tuple("USER", "ADMIN"));
	}

	@Test
	@DisplayName("수정되기 전 버전의 지연 피드백은 그 버전에 귀속하고 현재 버전의 신호에는 넣지 않는다")
	void attributesLateFeedbackToOldVersion() {
		MemoryView memory = active("GLOBAL", null);
		MemoryView edited = memories.change(memory.id(), memory.version(), "EDIT",
			new MemoryDraft("규칙", "수정한 본문", "GLOBAL", null));
		edited = memories.change(edited.id(), edited.version(), "APPROVE", null);

		FeedbackReceipt late = feedback.submitByAgent(agent, audience,
			command(edited, memory.version(), FeedbackOutcome.OUTDATED, UUID.randomUUID()));
		feedback.submitByAgent(agent, audience, command(edited, edited.version(), FeedbackOutcome.INCORRECT, UUID.randomUUID()));

		assertThat(late.lateVersion()).isTrue();
		assertThat(feedback.summary(memory.id())).extracting("version", "outcome")
			.contains(org.assertj.core.groups.Tuple.tuple(memory.version(), FeedbackOutcome.OUTDATED),
				org.assertj.core.groups.Tuple.tuple(edited.version(), FeedbackOutcome.INCORRECT));
		assertThat(feedback.signals(1)).filteredOn(s -> s.memoryId().equals(memory.id())).extracting("outcome")
			.containsExactly(FeedbackOutcome.INCORRECT);
	}

	@Test
	@DisplayName("없는 버전·미래 버전·후보 메모리·적용 범위 밖 메모리는 거절한다")
	void rejectsInvalidTargets() {
		MemoryView memory = active("GLOBAL", null);
		MemoryView tool = active("MACHINE", UUID.randomUUID().toString());
		UUID evidence = experience("PREFERENCE", "후보 근거 " + UUID.randomUUID());
		MemoryView candidate = memories.propose(new MemoryDraft("후보", "후보 본문 " + UUID.randomUUID(), "GLOBAL", null), List.of(evidence));

		assertThatThrownBy(() -> feedback.submitByAgent(agent, audience, command(memory, memory.version() + 1, FeedbackOutcome.HELPFUL, null)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> feedback.submitByAgent(agent, audience, command(memory, 0, FeedbackOutcome.HELPFUL, null)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> feedback.submitByAgent(agent, audience, command(candidate, candidate.version(), FeedbackOutcome.HELPFUL, null)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> feedback.submitByAgent(agent, audience, command(tool, tool.version(), FeedbackOutcome.HELPFUL, null)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> feedback.submitByAgent(agent, audience,
			new FeedbackCommand(UUID.randomUUID(), 1, FeedbackOutcome.HELPFUL, null, null, null)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(feedback.list(memory.id())).isEmpty();
	}

	@Test
	@DisplayName("조회만 하고 피드백이 없으면 어떤 결과도 세지 않는다")
	void countsOnlyRecordedFeedback() {
		MemoryView memory = active("GLOBAL", null);

		memories.search(audience, "규칙");

		assertThat(feedback.summary(memory.id())).isEmpty();
	}

	private LearningModel newCandidate(AtomicInteger calls, String type, String title, String content, boolean explicit) {
		return input -> {
			calls.incrementAndGet();
			List<Integer> refs = input.experiences().stream().filter(e -> e.type().equals(type)).map(LearningInput.Experience::ref).toList();
			return new LearningDecision(List.of(new Finding("NEW", refs, title, content, null, explicit, "이유")));
		};
	}

	@Test
	@DisplayName("같은 경험을 다시 처리하거나 같은 내용을 반복해도 근거가 늘지 않고 후보만 만든다")
	void doesNotInflateEvidence() {
		String text = "항상 탭으로 들여쓴다 " + UUID.randomUUID();
		experience("PREFERENCE", text);
		experience("PREFERENCE", text.toUpperCase());
		AtomicInteger calls = new AtomicInteger();

		LearningReport first = learning.analyze(newCandidate(calls, "PREFERENCE", "탭", "탭으로 들여쓴다 " + text, true));
		LearningReport second = learning.analyze(newCandidate(calls, "PREFERENCE", "탭", "탭으로 들여쓴다 " + text, true));

		assertThat(first.duplicates()).isEqualTo(1);
		assertThat(first.proposed()).isEqualTo(1);
		assertThat(second.analyzed()).isFalse();
		assertThat(calls).hasValue(1);
		assertThat(memories.list()).filteredOn(m -> m.content().contains(text)).hasSize(1)
			.allMatch(m -> m.status().equals("CANDIDATE"));
	}

	@Test
	@DisplayName("작업 id 없는 에이전트 추론은 기준을 채우지 못해 후보가 되지 않고 대기한다")
	void defersInference() {
		experience("SUCCESS", "빌드 성공 " + UUID.randomUUID());
		AtomicInteger calls = new AtomicInteger();

		LearningReport report = learning.analyze(newCandidate(calls, "SUCCESS", "규칙", "성공한 방식 " + UUID.randomUUID(), false));

		assertThat(report.proposed()).isZero();
		assertThat(report.deferred()).isPositive();
	}

	@Test
	@DisplayName("거절한 제안과 같은 내용은 다시 제안하지 않는다")
	void suppressesRejected() {
		String content = "거절될 규칙 " + UUID.randomUUID();
		experience("PREFERENCE", "첫 선호 " + UUID.randomUUID());
		AtomicInteger calls = new AtomicInteger();
		learning.analyze(newCandidate(calls, "PREFERENCE", "규칙", content, true));
		MemoryView candidate = memories.list().stream().filter(m -> m.content().equals(content)).findFirst().orElseThrow();
		memories.change(candidate.id(), candidate.version(), "REJECT", null);

		experience("PREFERENCE", "다른 표현의 선호 " + UUID.randomUUID());
		LearningReport report = learning.analyze(newCandidate(calls, "PREFERENCE", "규칙", content, true));

		assertThat(report.proposed()).isZero();
		assertThat(report.suppressed()).isPositive();
		assertThat(memories.list()).filteredOn(m -> m.content().equals(content)).hasSize(1);
	}

	@Test
	@DisplayName("확정 규칙과 충돌하는 경험은 규칙을 바꾸지 않고 검토 신호로 남긴다")
	void conflictBecomesFindingWithoutChangingRule() {
		MemoryView rule = active("GLOBAL", null);
		experience("FAILURE", "규칙을 따랐더니 실패 " + UUID.randomUUID());

		LearningReport report = learning.analyze(input -> {
			int ref = input.rules().stream().filter(r -> r.title().equals(rule.title()) && r.content().equals(rule.content()))
				.findFirst().orElseThrow().ref();
			return new LearningDecision(List.of(new Finding("CONFLICT",
				input.experiences().stream().filter(e -> e.type().equals("FAILURE")).map(LearningInput.Experience::ref).toList(),
				null, null, ref, false, "규칙과 충돌")));
		});

		assertThat(report.findings()).isEqualTo(1);
		assertThat(learning.findings()).anyMatch(f -> f.memoryId().equals(rule.id()) && f.kind().equals("CONFLICT"));
		assertThat(memories.list()).filteredOn(m -> m.id().equals(rule.id())).singleElement()
			.satisfies(m -> {
				assertThat(m.status()).isEqualTo("ACTIVE");
				assertThat(m.version()).isEqualTo(rule.version());
			});
	}

	@Test
	void retriesFailedBatchWithoutMixingProjects() {
		for (String text : List.of("A", "B"))
			memories.observe(new ExperienceView(null, "PREFERENCE", "상황", text, null, UUID.randomUUID(), null, null));
		assertThatThrownBy(() -> learning.analyze(input -> { throw new IllegalStateException(); }))
			.isInstanceOf(IllegalStateException.class);
		for (int i = 0; i < 2; i++) {
			assertThat(learning.analyze(input -> {
				assertThat(input.experiences()).hasSize(1);
				return new LearningDecision(List.of());
			}).examined()).isEqualTo(1);
		}
	}
}
