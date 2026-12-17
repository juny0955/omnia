package dev.junyoung.omnia.decision.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import dev.junyoung.omnia.decision.settings.DecisionSettings;
import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.BooleanQuestion;
import dev.junyoung.omnia.decision.ChoiceDecision;
import dev.junyoung.omnia.decision.ChoiceQuestion;
import dev.junyoung.omnia.decision.DecisionUnavailableException;
import dev.junyoung.omnia.decision.Policy;
import dev.junyoung.omnia.decision.Subject;
import dev.junyoung.omnia.decision.ScoreDecision;
import dev.junyoung.omnia.decision.ScoreQuestion;
import dev.junyoung.omnia.decision.internal.jev.JevAdapter;
import dev.junyoung.omnia.decision.internal.jev.JevResult;
import dev.junyoung.omnia.decision.internal.model.DecisionStatus;
import dev.junyoung.omnia.decision.internal.model.HistoryEntry;
import dev.junyoung.omnia.decision.internal.repository.DecisionHistoryRepository;

@DisplayName("판단 서비스")
class DecisionServiceTests {

	JevAdapter jev = mock(JevAdapter.class);
	HistoryRecorder recorder = mock(HistoryRecorder.class);
	DecisionSettings settings = mock(DecisionSettings.class);
	DecisionService service = new DecisionService(jev, recorder, settings);

	@BeforeEach void enable() { when(settings.enabled()).thenReturn(true); }

	@Test
	@DisplayName("꺼져 있으면 호출과 이력을 남기지 않는다")
	void disabled() {
		when(settings.enabled()).thenReturn(false);
		assertThatThrownBy(() -> service.decide(new Policy<>("p", new BooleanQuestion("질문")), "본문", null))
			.isInstanceOf(DecisionUnavailableException.class).hasMessage("판단 모델이 꺼져 있다");
		verifyNoInteractions(jev, recorder);
	}
	UUID agentId = UUID.randomUUID();

	private HistoryEntry recorded() {
		ArgumentCaptor<HistoryEntry> captor = ArgumentCaptor.forClass(HistoryEntry.class);
		verify(recorder).record(captor.capture());
		return captor.getValue();
	}

	@Test
	@DisplayName("판단 대상을 넘기면 성공과 실패 이력에 함께 남긴다")
	void recordsSubject() {
		BooleanQuestion question = new BooleanQuestion("가치가 있는가?");
		Subject subject = new Subject("inbox", UUID.randomUUID());
		when(jev.evaluate(question, "본문")).thenReturn(new JevResult<>(new BooleanDecision(0.5), "m", 1, 1));
		when(jev.evaluate(question, "실패")).thenThrow(new DecisionUnavailableException("실패", null));

		service.decide(new Policy<>("p", question), "본문", agentId, subject);
		assertThatThrownBy(() -> service.decide(new Policy<>("p", question), "실패", agentId, subject))
			.isInstanceOf(DecisionUnavailableException.class);

		ArgumentCaptor<HistoryEntry> captor = ArgumentCaptor.forClass(HistoryEntry.class);
		verify(recorder, org.mockito.Mockito.times(2)).record(captor.capture());
		assertThat(captor.getAllValues()).extracting(HistoryEntry::subject).containsOnly(subject);
	}

	@Test
	@DisplayName("판단 대상 없이 부르면 이력에도 대상이 없다")
	void recordsNoSubject() {
		BooleanQuestion question = new BooleanQuestion("가치가 있는가?");
		when(jev.evaluate(question, "본문")).thenReturn(new JevResult<>(new BooleanDecision(0.5), "m", 1, 1));

		service.decide(new Policy<>("p", question), "본문", agentId);

		assertThat(recorded().subject()).isNull();
	}

	@Test
	@DisplayName("Boolean 판단을 돌려주고 성공 이력을 남긴다")
	void booleanSuccess() {
		BooleanQuestion question = new BooleanQuestion("가치가 있는가?");
		when(jev.evaluate(question, "본문")).thenReturn(new JevResult<>(new BooleanDecision(0.63), "jev-1.14.0", 120, 12));

		BooleanDecision decision = service.decide(new Policy<>("inbox.retention-value", question), "본문", agentId);

		assertThat(decision.probability()).isEqualTo(0.63);
		HistoryEntry entry = recorded();
		assertThat(entry.purpose()).isEqualTo("inbox.retention-value");
		assertThat(entry.agentId()).isEqualTo(agentId);
		assertThat(entry.model()).isEqualTo("jev-1.14.0");
		assertThat(entry.status()).isEqualTo(DecisionStatus.SUCCEEDED);
		assertThat(entry.answer()).containsExactly(Map.entry("type", "boolean"), Map.entry("probability", 0.63));
		assertThat(entry.errorMessage()).isNull();
		assertThat(entry.inputTokens()).isEqualTo(120);
		assertThat(entry.outputTokens()).isEqualTo(12);
		assertThat(entry.durationMs()).isNotNegative();
	}

	@Test
	@DisplayName("Choice와 Score 답도 유형을 붙여 이력에 남긴다")
	void choiceAndScoreAnswers() {
		ChoiceQuestion choice = new ChoiceQuestion("종류는?", Map.of("a", "가", "b", "나"));
		when(jev.evaluate(choice, "본문")).thenReturn(
			new JevResult<>(new ChoiceDecision("a", Map.of("a", 0.9, "b", 0.1)), "m", null, null));
		service.decide(new Policy<>("p.choice", choice), "본문", null);

		ScoreQuestion score = new ScoreQuestion("유용한가?", List.of("낮음", "높음"));
		when(jev.evaluate(score, "본문")).thenReturn(new JevResult<>(new ScoreDecision(0.7), "m", null, null));
		service.decide(new Policy<>("p.score", score), "본문", null);

		ArgumentCaptor<HistoryEntry> captor = ArgumentCaptor.forClass(HistoryEntry.class);
		verify(recorder, org.mockito.Mockito.times(2)).record(captor.capture());
		assertThat(captor.getAllValues().get(0).answer()).containsEntry("type", "choice").containsEntry("choice", "a")
			.containsEntry("probabilities", Map.of("a", 0.9, "b", 0.1));
		assertThat(captor.getAllValues().get(1).answer()).containsEntry("type", "score").containsEntry("score", 0.7);
		assertThat(captor.getAllValues().get(0).agentId()).isNull();
	}

	@Test
	@DisplayName("호출이 실패하면 실패 이력을 남기고 예외를 그대로 던진다")
	void failureIsRecordedAndRethrown() {
		BooleanQuestion question = new BooleanQuestion("질문");
		DecisionUnavailableException failure = new DecisionUnavailableException("Jev 호출에 실패했다",
			new RuntimeException("원인에 섞인 본문 secret-value"));
		when(jev.evaluate(question, "본문")).thenThrow(failure);

		assertThatThrownBy(() -> service.decide(new Policy<>("p", question), "본문", agentId)).isSameAs(failure);

		HistoryEntry entry = recorded();
		assertThat(entry.status()).isEqualTo(DecisionStatus.FAILED);
		assertThat(entry.errorMessage()).isEqualTo("Jev 호출에 실패했다");
		assertThat(entry.answer()).isNull();
		assertThat(entry.model()).isNull();
		assertThat(entry.inputTokens()).isNull();
	}

	@Test
	@DisplayName("예상하지 못한 예외는 클래스 이름만 이력에 남긴다")
	void unexpectedExceptionKeepsOnlyClassName() {
		BooleanQuestion question = new BooleanQuestion("질문");
		when(jev.evaluate(question, "본문")).thenThrow(new IllegalStateException("본문 secret-value"));

		assertThatThrownBy(() -> service.decide(new Policy<>("p", question), "본문", null))
			.isInstanceOf(IllegalStateException.class);

		assertThat(recorded().errorMessage()).isEqualTo("IllegalStateException");
	}

	@Test
	@DisplayName("긴 실패 메시지는 300자로 자른다")
	void truncatesLongErrorMessage() {
		BooleanQuestion question = new BooleanQuestion("질문");
		when(jev.evaluate(question, "본문")).thenThrow(new DecisionUnavailableException("가".repeat(500), null));

		assertThatThrownBy(() -> service.decide(new Policy<>("p", question), "본문", null))
			.isInstanceOf(DecisionUnavailableException.class);

		assertThat(recorded().errorMessage()).hasSize(300);
	}

	@Test
	@DisplayName("정책이 없거나 입력이 비어 있으면 호출도 이력도 없다")
	void invalidArguments() {
		Policy<BooleanDecision> policy = new Policy<>("p", new BooleanQuestion("질문"));

		assertThatThrownBy(() -> service.decide(null, "본문", null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.decide(policy, " ", null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.decide(policy, null, null)).isInstanceOf(IllegalArgumentException.class);

		verifyNoInteractions(jev, recorder);
	}

	@Test
	@DisplayName("이력 저장이 실패해도 판단 결과는 돌려준다")
	void historyFailureDoesNotAffectResult() {
		DecisionHistoryRepository repository = mock(DecisionHistoryRepository.class);
		doThrow(new IllegalStateException("DB 오류")).when(repository).insert(any());
		DecisionService withRealRecorder = new DecisionService(jev, new HistoryRecorder(repository), settings);
		BooleanQuestion question = new BooleanQuestion("질문");
		when(jev.evaluate(question, "본문")).thenReturn(new JevResult<>(new BooleanDecision(0.4), "m", 1, 1));

		BooleanDecision decision = withRealRecorder.decide(new Policy<>("p", question), "본문", null);

		assertThat(decision.probability()).isEqualTo(0.4);
		verify(repository).insert(any());
		verify(recorder, never()).record(any());
	}
}
