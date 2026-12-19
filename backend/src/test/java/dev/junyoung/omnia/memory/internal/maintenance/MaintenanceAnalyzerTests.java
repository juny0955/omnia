package dev.junyoung.omnia.memory.internal.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MaintenanceRequest;
import dev.junyoung.omnia.memory.MaintenanceService;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.memory.ProposalView;
import dev.junyoung.omnia.memory.feedback.FeedbackOutcome;
import dev.junyoung.omnia.memory.feedback.FeedbackSignal;
import dev.junyoung.omnia.memory.feedback.FeedbackView;
import dev.junyoung.omnia.memory.feedback.MemoryFeedback;
import dev.junyoung.omnia.memory.maintenance.MaintenanceDecision;
import dev.junyoung.omnia.memory.maintenance.MaintenanceLlm;

@DisplayName("기억 유지보수 분석기")
class MaintenanceAnalyzerTests {

	MemoryService memory = mock(MemoryService.class);
	MemoryFeedback feedback = mock(MemoryFeedback.class);
	MaintenanceService maintenance = mock(MaintenanceService.class);
	MaintenanceStore store = mock(MaintenanceStore.class);
	MaintenanceLlm llm = mock(MaintenanceLlm.class);
	MaintenanceAnalyzer analyzer = new MaintenanceAnalyzer(memory, feedback, maintenance, store);

	UUID id = UUID.randomUUID();
	UUID otherId = UUID.randomUUID();
	UUID findingId = UUID.randomUUID();
	UUID experienceId = UUID.randomUUID();
	MemoryView target = new MemoryView(id, "워크트리", "공통 규칙", "GLOBAL", null, "ACTIVE", 3);
	MemoryView other = new MemoryView(otherId, "자원", "머신 제약", "GLOBAL", null, "ACTIVE", 2);

	@BeforeEach
	void setUp() throws Exception {
		when(memory.list()).thenReturn(List.of(target, other));
		when(store.openFindings()).thenReturn(List.of());
		when(feedback.signals(anyInt())).thenReturn(List.of());
		when(maintenance.create(any())).thenReturn(proposal());
	}

	private ProposalView proposal() {
		return new ProposalView(UUID.randomUUID(), "t", "c", "GLOBAL", null, "PENDING", 1, "r", "b", "EDIT", List.of());
	}

	private void finding() {
		when(store.openFindings()).thenReturn(List.of(new MaintenanceStore.Finding(findingId, "CONFLICT", id, "충돌")));
		when(store.experiences(findingId)).thenReturn(List.of(
			new ExperienceView(experienceId, "CORRECTION", "ctx", "obs", "fb", null, null, null)));
	}

	private MaintenanceDecision edit() {
		return new MaintenanceDecision("EDIT", "구체화", List.of(id),
			List.of(new MaintenanceDecision.Output("새 제목", "새 내용", "PROJECT", UUID.randomUUID().toString())));
	}

	@Test
	@DisplayName("새 검토 대상이 없으면 LLM을 호출하지 않는다")
	void noInputNoCall() throws Exception {
		assertThat(analyzer.analyze(llm, 5)).isZero();

		verify(llm, never()).decide(any(), any());
	}

	@Test
	@DisplayName("이미 검토했거나 검토 중인 제안이 있는 입력은 LLM을 호출하지 않는다")
	void skipsHandledAndPending() throws Exception {
		finding();
		when(store.handled("finding:" + findingId)).thenReturn(true);

		assertThat(analyzer.analyze(llm, 5)).isZero();

		when(store.handled("finding:" + findingId)).thenReturn(false);
		when(store.hasPending(id)).thenReturn(true);

		assertThat(analyzer.analyze(llm, 5)).isZero();
		verify(llm, never()).decide(any(), any());
	}

	@Test
	@DisplayName("ACTIVE가 아닌 기억의 발견은 무시한다")
	void ignoresInactiveTarget() throws Exception {
		finding();
		when(memory.list()).thenReturn(List.of(new MemoryView(id, "t", "c", "GLOBAL", null, "SUSPENDED", 3)));

		assertThat(analyzer.analyze(llm, 5)).isZero();

		verify(llm, never()).decide(any(), any());
	}

	@Test
	@DisplayName("발견을 근거와 함께 ANALYZER 제안으로 만들고 기록한다. 범위는 SCOPE가 아니면 원본을 따른다")
	void proposesFromFinding() throws Exception {
		finding();
		when(llm.decide(any(), any())).thenReturn(edit());

		assertThat(analyzer.analyze(llm, 5)).isEqualTo(1);

		ArgumentCaptor<MaintenanceRequest> captor = ArgumentCaptor.forClass(MaintenanceRequest.class);
		verify(maintenance).create(captor.capture());
		MaintenanceRequest request = captor.getValue();
		assertThat(request.action()).isEqualTo("EDIT");
		assertThat(request.origin()).isEqualTo("ANALYZER");
		assertThat(request.sources()).extracting("memoryId", "version").containsExactly(
			org.assertj.core.groups.Tuple.tuple(id, 3));
		assertThat(request.outputs()).extracting("scope", "scopeKey").containsExactly(
			org.assertj.core.groups.Tuple.tuple("GLOBAL", null));
		assertThat(request.experienceIds()).containsExactly(experienceId);
		verify(store).record(eq("finding:" + findingId), eq(id), eq(3), any(UUID.class));
	}

	@Test
	@DisplayName("GLOBAL 범위 변경은 LLM의 범위 키를 무시한다")
	void globalScopeIgnoresKey() throws Exception {
		finding();
		when(llm.decide(any(), any())).thenReturn(new MaintenanceDecision("SCOPE", "범위 변경", List.of(id),
			List.of(new MaintenanceDecision.Output("제목", "내용", "GLOBAL", ""))));

		assertThat(analyzer.analyze(llm, 5)).isEqualTo(1);

		ArgumentCaptor<MaintenanceRequest> captor = ArgumentCaptor.forClass(MaintenanceRequest.class);
		verify(maintenance).create(captor.capture());
		assertThat(captor.getValue().outputs().get(0).scopeKey()).isNull();
	}

	@Test
	@DisplayName("전역 외 범위의 빈 키는 검증에 전달한다")
	void scopedKeyIsPreserved() throws Exception {
		finding();
		for (String scope : List.of("PROJECT", "MACHINE", "TOOL")) {
			when(llm.decide(any(), any())).thenReturn(new MaintenanceDecision("SCOPE", "범위 변경", List.of(id),
				List.of(new MaintenanceDecision.Output("제목", "내용", scope, ""))));
			analyzer.analyze(llm, 5);
		}

		ArgumentCaptor<MaintenanceRequest> captor = ArgumentCaptor.forClass(MaintenanceRequest.class);
		verify(maintenance, org.mockito.Mockito.times(3)).create(captor.capture());
		assertThat(captor.getAllValues()).allSatisfy(request ->
			assertThat(request.outputs().get(0).scopeKey()).isEmpty());
	}

	@Test
	@DisplayName("MERGE는 같은 범위 후보를 명시한 버전으로 묶는다")
	void mergesWithCandidateVersion() throws Exception {
		finding();
		when(llm.decide(any(), any())).thenReturn(new MaintenanceDecision("MERGE", "중복", List.of(id, otherId),
			List.of(new MaintenanceDecision.Output("통합", "통합 내용", null, null))));

		assertThat(analyzer.analyze(llm, 5)).isEqualTo(1);

		ArgumentCaptor<MaintenanceRequest> captor = ArgumentCaptor.forClass(MaintenanceRequest.class);
		verify(maintenance).create(captor.capture());
		assertThat(captor.getValue().sources()).extracting("memoryId", "version").containsExactly(
			org.assertj.core.groups.Tuple.tuple(id, 3), org.assertj.core.groups.Tuple.tuple(otherId, 2));
	}

	@Test
	@DisplayName("후보 밖 원본이나 다른 범위의 기억을 쓴 판단은 제안하지 않고 입력을 처리 완료로 남긴다")
	void rejectsOutOfBoundsSources() throws Exception {
		finding();
		UUID stranger = UUID.randomUUID();
		when(llm.decide(any(), any())).thenReturn(new MaintenanceDecision("MERGE", "중복", List.of(id, stranger),
			List.of(new MaintenanceDecision.Output("통합", "통합 내용", null, null))));

		assertThat(analyzer.analyze(llm, 5)).isZero();

		verify(maintenance, never()).create(any());
		verify(store).record("finding:" + findingId, id, 3, null);
	}

	@Test
	@DisplayName("변경이 필요 없다는 판단은 제안 없이 처리 완료로 남겨 다시 묻지 않는다")
	void noneIsRecorded() throws Exception {
		finding();
		when(llm.decide(any(), any())).thenReturn(new MaintenanceDecision("NONE", "충분", List.of(), List.of()));

		assertThat(analyzer.analyze(llm, 5)).isZero();

		verify(maintenance, never()).create(any());
		verify(store).record("finding:" + findingId, id, 3, null);
	}

	@Test
	@DisplayName("LLM 실패나 버전 충돌은 기록하지 않아 다음 실행에서 다시 시도한다")
	void failureIsRetried() throws Exception {
		finding();
		when(llm.decide(any(), any())).thenThrow(new IllegalStateException("모델 오류")).thenReturn(edit());

		assertThat(analyzer.analyze(llm, 5)).isZero();

		when(maintenance.create(any())).thenThrow(new ConcurrentModificationException());

		assertThat(analyzer.analyze(llm, 5)).isZero();
		verify(store, never()).record(any(), any(), anyInt(), any());
	}

	@Test
	@DisplayName("중단되면 남은 입력을 묻지 않고 중단 상태를 유지한다")
	void interruptStopsRun() throws Exception {
		when(store.openFindings()).thenReturn(List.of(
			new MaintenanceStore.Finding(UUID.randomUUID(), "SUPPORT", id, "a"),
			new MaintenanceStore.Finding(UUID.randomUUID(), "SUPPORT", otherId, "b")));
		when(llm.decide(any(), any())).thenThrow(new InterruptedException());

		assertThat(analyzer.analyze(llm, 5)).isZero();

		assertThat(Thread.interrupted()).isTrue();
		verify(llm).decide(any(), any());
	}

	@Test
	@DisplayName("현재 버전의 부정 피드백 신호를 기억·버전당 한 번만 분석한다")
	void feedbackSignal() throws Exception {
		when(feedback.signals(MaintenanceAnalyzer.MIN_NEGATIVE_FEEDBACK)).thenReturn(List.of(
			new FeedbackSignal(id, 3, FeedbackOutcome.INCORRECT, 2, 1, OffsetDateTime.now()),
			new FeedbackSignal(id, 3, FeedbackOutcome.OUTDATED, 2, 0, OffsetDateTime.now())));
		when(feedback.list(id)).thenReturn(List.of(new FeedbackView(UUID.randomUUID(), id, 3, null, "USER", null,
			"ADMIN", FeedbackOutcome.INCORRECT, "더 이상 맞지 않음", OffsetDateTime.now())));
		when(llm.decide(any(), any())).thenReturn(new MaintenanceDecision("ARCHIVE", "폐기", List.of(id), List.of()));

		assertThat(analyzer.analyze(llm, 5)).isEqualTo(1);

		ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
		verify(llm).decide(any(), prompt.capture());
		assertThat(prompt.getValue()).contains("더 이상 맞지 않음");
		verify(store).record(eq("feedback:" + id + ":3"), eq(id), eq(3), any(UUID.class));
	}

	@Test
	@DisplayName("현재 버전과 다른 버전의 피드백 신호는 무시한다")
	void ignoresStaleSignal() throws Exception {
		when(feedback.signals(anyInt())).thenReturn(List.of(
			new FeedbackSignal(id, 2, FeedbackOutcome.INCORRECT, 3, 0, OffsetDateTime.now())));

		assertThat(analyzer.analyze(llm, 5)).isZero();

		verify(llm, never()).decide(any(), any());
	}

	@Test
	@DisplayName("한 번에 최대 개수까지만 LLM에 묻는다")
	void limitsCalls() throws Exception {
		when(store.openFindings()).thenReturn(List.of(
			new MaintenanceStore.Finding(UUID.randomUUID(), "SUPPORT", id, "a"),
			new MaintenanceStore.Finding(UUID.randomUUID(), "SUPPORT", otherId, "b")));
		when(llm.decide(any(), any())).thenReturn(new MaintenanceDecision("NONE", "충분", null, null));

		analyzer.analyze(llm, 1);

		verify(llm).decide(any(), any());
	}
}
