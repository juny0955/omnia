package dev.junyoung.omnia.memory.internal.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.memory.MemoryAudience;
import dev.junyoung.omnia.memory.feedback.FeedbackCommand;
import dev.junyoung.omnia.memory.feedback.FeedbackOutcome;

@DisplayName("피드백 수락 규칙")
class FeedbackRulesTests {

	UUID project = UUID.randomUUID();
	UUID machine = UUID.randomUUID();
	MemoryAudience audience = new MemoryAudience(UUID.randomUUID(), project, null, "claude");

	@Test
	@DisplayName("전역은 누구에게나, 나머지는 대상이 일치할 때만 적용된다")
	void appliesByScope() {
		assertThat(FeedbackRules.applies("GLOBAL", null, audience)).isTrue();
		assertThat(FeedbackRules.applies("PROJECT", project.toString(), audience)).isTrue();
		assertThat(FeedbackRules.applies("PROJECT", UUID.randomUUID().toString(), audience)).isFalse();
		assertThat(FeedbackRules.applies("TOOL", "claude", audience)).isTrue();
		assertThat(FeedbackRules.applies("TOOL", "codex", audience)).isFalse();
	}

	@Test
	@DisplayName("확인할 수 없는 기기와 알 수 없는 범위는 적용되지 않는다")
	void unverifiableScopesDoNotApply() {
		assertThat(FeedbackRules.applies("MACHINE", machine.toString(), audience)).isFalse();
		assertThat(FeedbackRules.applies("MACHINE", machine.toString(),
			new MemoryAudience(audience.agentId(), project, machine, null))).isTrue();
		assertThat(FeedbackRules.applies("OTHER", null, audience)).isFalse();
		assertThat(FeedbackRules.applies("PROJECT", project.toString(), new MemoryAudience(audience.agentId(), null, null, null)))
			.isFalse();
	}

	@Test
	@DisplayName("후보와 거절 메모리에는 피드백할 수 없다")
	void acceptsServedStatusesOnly() {
		assertThat(FeedbackRules.acceptsStatus("ACTIVE")).isTrue();
		assertThat(FeedbackRules.acceptsStatus("SUSPENDED")).isTrue();
		assertThat(FeedbackRules.acceptsStatus("ARCHIVED")).isTrue();
		assertThat(FeedbackRules.acceptsStatus("CANDIDATE")).isFalse();
		assertThat(FeedbackRules.acceptsStatus("REJECTED")).isFalse();
	}

	@Test
	@DisplayName("사유는 짧은 한 줄만 받고 비밀값·개인 정보로 보이면 거절한다")
	void cleansReason() {
		assertThat(FeedbackRules.cleanReason("  규칙이 낡았다 ")).isEqualTo("규칙이 낡았다");
		assertThat(FeedbackRules.cleanReason(null)).isEmpty();
		for (String bad : new String[] {"a".repeat(201), "첫 줄\n둘째 줄", "Bearer abcdefghijkl", "password=hunter2",
			"문의 me@example.com", "sk-abcdefghijklmnopqrstu", "A".repeat(32)})
			assertThatThrownBy(() -> FeedbackRules.cleanReason(bad)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("재전송 키는 작업, 요청, 내용 순으로 정한다")
	void dedupKeyPrecedence() {
		UUID memory = UUID.randomUUID();
		UUID task = UUID.randomUUID();
		var byTask = new FeedbackCommand(memory, 1, FeedbackOutcome.HELPFUL, "", task, "r");
		var sameTaskOtherOutcome = new FeedbackCommand(memory, 1, FeedbackOutcome.INCORRECT, "다른 사유", task, null);
		var byRequest = new FeedbackCommand(memory, 1, FeedbackOutcome.HELPFUL, "", null, "r1");
		var byContent = new FeedbackCommand(memory, 1, FeedbackOutcome.HELPFUL, "사유", null, null);

		assertThat(FeedbackRules.dedupKey(byTask, "")).isEqualTo(FeedbackRules.dedupKey(sameTaskOtherOutcome, "다른 사유"));
		assertThat(FeedbackRules.dedupKey(byRequest, "")).isEqualTo("request:r1");
		assertThat(FeedbackRules.dedupKey(byContent, "사유")).startsWith("content:")
			.isEqualTo(FeedbackRules.dedupKey(byContent, "사유"))
			.isNotEqualTo(FeedbackRules.dedupKey(new FeedbackCommand(memory, 1, FeedbackOutcome.INCORRECT, "사유", null, null), "사유"));
	}
}
