package dev.junyoung.omnia.curation.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.agent.directory.AgentProfile;
import dev.junyoung.omnia.curation.administration.CurationSetting;
import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.administration.InstructionView;
import dev.junyoung.omnia.curation.internal.CurationProperties;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor;
import dev.junyoung.omnia.curation.internal.model.ItemOutcome;
import dev.junyoung.omnia.curation.internal.model.ItemRecord;
import dev.junyoung.omnia.curation.internal.model.RunResult;
import dev.junyoung.omnia.curation.internal.model.RunStart;
import dev.junyoung.omnia.curation.internal.model.RunStatus;
import dev.junyoung.omnia.curation.internal.model.SystemAgent;
import dev.junyoung.omnia.curation.internal.model.TriggerType;
import dev.junyoung.omnia.curation.internal.processing.ItemProcessor;
import dev.junyoung.omnia.curation.internal.processing.RunContext;
import dev.junyoung.omnia.curation.internal.repository.SettingRepository;

@DisplayName("큐레이션 실행기")
class CurationRunnerTests {

	dev.junyoung.omnia.decision.settings.DecisionSettings decisionSettings = mock(dev.junyoung.omnia.decision.settings.DecisionSettings.class);

	SettingRepository settings = mock(SettingRepository.class);
	CurationRunRecorder recorder = mock(CurationRunRecorder.class);
	AgentDirectory agents = mock(AgentDirectory.class);
	CurationExecutor executor = mock(CurationExecutor.class);
	CurationExecutor.Session session = mock(CurationExecutor.Session.class);
	InstructionService instructions = mock(InstructionService.class);
	PromptTemplates templates = mock(PromptTemplates.class);
	ItemProcessor processor = mock(ItemProcessor.class);
	ExecutorService runExecutor = mock(ExecutorService.class);
	LearningStep learning = mock(LearningStep.class);
	UUID runId = UUID.randomUUID();
	UUID modelId = UUID.randomUUID();
	CurationRunner runner;

	@BeforeEach
	void setUp() throws Exception {
		when(decisionSettings.enabled()).thenReturn(true);
		when(learning.run(any(), any())).thenReturn(dev.junyoung.omnia.memory.learning.LearningReport.EMPTY);
		runner = runnerWith(CurationProperties.defaults());
		when(recorder.start(any())).thenReturn(runId);
		when(recorder.recordModel(any(), any())).thenReturn(true);
		when(executor.open(modelId)).thenReturn(session);
		when(session.model()).thenReturn("test-model");
		when(instructions.snapshot()).thenReturn(Map.of(InstructionDomain.KNOWLEDGE,
			new InstructionView(InstructionDomain.KNOWLEDGE, 4, "지침 본문", false, OffsetDateTime.now())));
		when(templates.compose(InstructionDomain.KNOWLEDGE, "지침 본문", false)).thenReturn("합친 프롬프트");
		when(settings.get()).thenReturn(setting(true, modelId, null, 10));
		systemAgent(AgentStatus.ACTIVE, Set.of(Permission.CURATION_PROCESS));
	}

	private CurationRunner runnerWith(CurationProperties properties) {
		var tuning = mock(CurationTuningService.class);
		when(tuning.snapshot()).thenReturn(new TuningSnapshot(true, 0.3, 0.7, 0.7, properties.maxConsecutiveFailures(), properties.maxChanges()));
		return new CurationRunner(settings, recorder, agents, executor, instructions, templates, processor, tuning, decisionSettings,
			runExecutor, learning);
	}

	@Test
	@DisplayName("실행 시작 후 설정 변경은 다음 실행부터 적용한다")
	void snapshotsTuningAtRunStart() {
		var tuning = mock(CurationTuningService.class);
		var first = new TuningSnapshot(true, 0.3, 0.7, 0.7, 3, 20);
		var second = new TuningSnapshot(false, 0.5, 0.8, 0.8, 2, 4);
		when(tuning.snapshot()).thenReturn(first, second);
		runner = new CurationRunner(settings, recorder, agents, executor, instructions, templates, processor, tuning, decisionSettings, runExecutor, learning);
		when(processor.processNext(any())).thenReturn(Optional.empty());
		runner.runInBackground(TriggerType.MANUAL);
		runner.runInBackground(TriggerType.MANUAL);
		var tasks = ArgumentCaptor.forClass(Runnable.class);
		verify(runExecutor, times(2)).execute(tasks.capture());
		tasks.getAllValues().forEach(Runnable::run);
		var contexts = ArgumentCaptor.forClass(RunContext.class);
		verify(processor, times(2)).processNext(contexts.capture());
		assertThat(contexts.getAllValues().get(0).tuning()).isEqualTo(first);
		assertThat(contexts.getAllValues().get(1).tuning()).isEqualTo(second);
	}

	@Test
	@DisplayName("전체 판단이 꺼지면 큐레이션 판단도 끈다")
	void globalSwitchDisablesDecision() {
		when(decisionSettings.enabled()).thenReturn(false);
		when(processor.processNext(any())).thenReturn(Optional.empty());
		runner.run(TriggerType.MANUAL);
		var context = ArgumentCaptor.forClass(RunContext.class);
		verify(processor).processNext(context.capture());
		assertThat(context.getValue().tuning().decisionEnabled()).isFalse();
	}

	private static CurationSetting setting(boolean enabled, UUID modelId, UUID agentId, int maxItems) {
		return new CurationSetting(enabled, modelId, agentId, null, "Asia/Seoul", maxItems, 90, OffsetDateTime.now());
	}

	private void systemAgent(AgentStatus status, Set<Permission> permissions) {
		when(agents.find(SystemAgent.ID)).thenReturn(
			Optional.of(new AgentProfile(SystemAgent.ID, "omnia-curator", AgentType.INTERNAL, status, permissions)));
	}

	private ItemRecord record(ItemOutcome outcome) {
		return new ItemRecord(UUID.randomUUID(), outcome,
			outcome == ItemOutcome.SUCCEEDED ? "COMPLETED" : "PENDING", null, Instant.now(), Instant.now(), 1, 1);
	}

	private void assertSkipped(RunResult result, String reason) {
		assertThat(result.status()).isEqualTo(RunStatus.SKIPPED);
		verify(recorder).finish(eq(runId), eq(RunStatus.SKIPPED), org.mockito.ArgumentMatchers.contains(reason));
		verify(processor, never()).processNext(any());
	}

	@Test
	@DisplayName("꺼져 있으면 항목을 선점하지 않고 건너뛴다")
	void skipsWhenDisabled() throws Exception {
		when(settings.get()).thenReturn(setting(false, modelId, null, 10));

		RunResult result = runner.run(TriggerType.MANUAL);

		assertSkipped(result, "꺼져 있습니다");
		verify(executor, never()).open(any());
	}

	@Test
	@DisplayName("외부 에이전트를 골랐으면 내장으로 대체하지 않고 선점 없이 건너뛴다")
	void skipsExternalAgent() throws Exception {
		UUID external = UUID.randomUUID();
		when(settings.get()).thenReturn(setting(true, modelId, external, 10));

		RunResult result = runner.run(TriggerType.SCHEDULE);

		assertSkipped(result, "외부 에이전트 실행은 아직 지원하지 않습니다");
		verify(executor, never()).open(any());
		var start = ArgumentCaptor.forClass(RunStart.class);
		verify(recorder).start(start.capture());
		assertThat(start.getValue().agentId()).isEqualTo(external);
		assertThat(start.getValue().llmModelId()).isNull();
		assertThat(start.getValue().triggerType()).isEqualTo(TriggerType.SCHEDULE);
	}

	@Test
	@DisplayName("시스템 에이전트가 없거나 비활성이거나 권한이 없으면 선점 없이 건너뛴다")
	void skipsWhenSystemAgentUnusable() {
		when(agents.find(SystemAgent.ID)).thenReturn(Optional.empty());
		assertSkipped(runner.run(TriggerType.MANUAL), "시스템 에이전트를 찾을 수 없습니다");

		systemAgent(AgentStatus.DISABLED, Set.of(Permission.CURATION_PROCESS));
		runner.run(TriggerType.MANUAL);
		verify(recorder).finish(eq(runId), eq(RunStatus.SKIPPED), eq("비활성 시스템 에이전트입니다"));

		systemAgent(AgentStatus.ACTIVE, Set.of());
		runner.run(TriggerType.MANUAL);
		verify(recorder).finish(eq(runId), eq(RunStatus.SKIPPED), eq("권한이 없습니다: curation:process"));
		verify(processor, never()).processNext(any());
	}

	@Test
	@DisplayName("지침 버전과 모델을 기록하고 합친 프롬프트로 항목을 대기열이 빌 때까지 처리한다")
	void processesUntilQueueEmpty() {
		ItemRecord first = record(ItemOutcome.SUCCEEDED);
		ItemRecord second = record(ItemOutcome.SUCCEEDED);
		when(processor.processNext(any())).thenAnswer(invocation -> {
			RunContext context = invocation.getArgument(0);
			assertThat(context.prompt().apply(InstructionDomain.KNOWLEDGE, false)).isEqualTo("합친 프롬프트");
			return Optional.of(first);
		}).thenReturn(Optional.of(second), Optional.empty());

		RunResult result = runner.run(TriggerType.MANUAL);

		assertThat(result.status()).isEqualTo(RunStatus.SUCCEEDED);
		var start = ArgumentCaptor.forClass(RunStart.class);
		verify(recorder).start(start.capture());
		assertThat(start.getValue().agentId()).isEqualTo(SystemAgent.ID);
		assertThat(start.getValue().llmModelId()).isEqualTo(modelId);
		var context = ArgumentCaptor.forClass(RunContext.class);
		verify(processor, times(3)).processNext(context.capture());
		assertThat(context.getValue().agentId()).isEqualTo(SystemAgent.ID);
		assertThat(context.getValue().session()).isSameAs(session);
		assertThat(context.getValue().itemTimeout()).isEqualTo(Duration.ofSeconds(90));
		verify(recorder).recordInstruction(runId, InstructionDomain.KNOWLEDGE, 4);
		verify(recorder).recordItem(runId, first);
		verify(recorder).recordItem(runId, second);
		verify(recorder, times(1)).recordModel(runId, "test-model");
		verify(recorder).finish(runId, RunStatus.SUCCEEDED, null);
	}

	@Test
	@DisplayName("모델 이름은 실행 주체를 연 직후 첫 항목을 처리하기 전에 기록한다")
	void recordsModelBeforeFirstItem() {
		when(processor.processNext(any())).thenReturn(Optional.empty());

		runner.run(TriggerType.MANUAL);

		var order = org.mockito.Mockito.inOrder(recorder, processor);
		order.verify(recorder).recordModel(runId, "test-model");
		order.verify(processor).processNext(any());
	}

	@Test
	@DisplayName("항목 처리가 모두 실패한 실행에도 모델 이름이 남는다")
	void recordsModelWhenEveryItemFails() {
		when(processor.processNext(any())).thenReturn(Optional.of(record(ItemOutcome.FAILED)));

		RunResult result = runner.run(TriggerType.MANUAL);

		assertThat(result.status()).isEqualTo(RunStatus.FAILED);
		verify(recorder).recordModel(runId, "test-model");
	}

	@Test
	@DisplayName("처리할 항목이 없는 실행에도 모델 이름이 남는다")
	void recordsModelWhenNothingToProcess() {
		when(processor.processNext(any())).thenReturn(Optional.empty());

		RunResult result = runner.run(TriggerType.MANUAL);

		assertThat(result.status()).isEqualTo(RunStatus.SKIPPED);
		verify(recorder).recordModel(runId, "test-model");
	}

	@Test
	@DisplayName("모델 이름을 모르는 실행 주체면 모델을 기록하지 않는다")
	void skipsModelWhenUnknown() {
		when(session.model()).thenReturn(null);
		when(processor.processNext(any())).thenReturn(Optional.empty());

		runner.run(TriggerType.MANUAL);

		verify(recorder, never()).recordModel(any(), any());
	}

	@Test
	@DisplayName("기본 지침을 썼으면 버전 없이 기록한다")
	void recordsDefaultInstruction() {
		when(instructions.snapshot()).thenReturn(Map.of(InstructionDomain.KNOWLEDGE,
			new InstructionView(InstructionDomain.KNOWLEDGE, null, "기본", true, null)));
		when(processor.processNext(any())).thenAnswer(invocation -> {
			RunContext context = invocation.getArgument(0);
			context.prompt().apply(InstructionDomain.KNOWLEDGE, false);
			return Optional.empty();
		});

		runner.run(TriggerType.MANUAL);

		verify(recorder).recordInstruction(runId, InstructionDomain.KNOWLEDGE, null);
	}

	@Test
	@DisplayName("처리할 항목이 하나도 없으면 건너뜀으로 끝낸다")
	void skipsWhenNothingToProcess() {
		when(processor.processNext(any())).thenReturn(Optional.empty());

		RunResult result = runner.run(TriggerType.SCHEDULE);

		assertThat(result.status()).isEqualTo(RunStatus.SKIPPED);
		verify(recorder).finish(runId, RunStatus.SKIPPED, "처리할 항목이 없습니다");
	}

	@Test
	@DisplayName("항목이 없어도 새 경험을 분석했으면 성공으로 끝낸다")
	void succeedsWhenOnlyLearningRan() {
		when(processor.processNext(any())).thenReturn(Optional.empty());
		when(learning.run(eq(modelId), any())).thenReturn(new dev.junyoung.omnia.memory.learning.LearningReport(3, 1, 1, 0, 0, 0, 1));

		assertThat(runner.run(TriggerType.SCHEDULE).status()).isEqualTo(RunStatus.SUCCEEDED);
	}

	@Test
	@DisplayName("분석 결과 저장 실패는 실행 상태를 바꾸지 않는다")
	void learningStorageFailureDoesNotFailRun() {
		when(processor.processNext(any())).thenReturn(Optional.empty());
		var report = new dev.junyoung.omnia.memory.learning.LearningReport(3, 1, 1, 0, 0, 0, 1);
		when(learning.run(eq(modelId), any())).thenReturn(report);
		org.mockito.Mockito.doThrow(new IllegalStateException("저장 실패")).when(recorder).recordLearning(runId, report);
		assertThat(runner.run(TriggerType.MANUAL).status()).isEqualTo(RunStatus.SUCCEEDED);
	}

	@Test
	@DisplayName("중복만 있는 분석도 기록하지만 실행 상태는 건너뜀이다")
	void duplicateOnlyLearningIsRecorded() {
		when(processor.processNext(any())).thenReturn(Optional.empty());
		var report = new dev.junyoung.omnia.memory.learning.LearningReport(2, 2, 0, 0, 0, 0, 0);
		when(learning.run(eq(modelId), any())).thenReturn(report);
		assertThat(runner.run(TriggerType.MANUAL).status()).isEqualTo(RunStatus.SKIPPED);
		verify(recorder).recordLearning(runId, report);
	}

	@Test
	@DisplayName("항목이 없을 때 학습 분석이 실패하면 실행을 실패로 끝낸다")
	void failsWhenOnlyLearningFailed() {
		when(processor.processNext(any())).thenReturn(Optional.empty());
		when(learning.run(eq(modelId), any())).thenThrow(new IllegalStateException("모델 오류"));

		assertThat(runner.run(TriggerType.SCHEDULE).status()).isEqualTo(RunStatus.FAILED);
	}

	@Test
	@DisplayName("항목을 처리한 실행은 학습 분석이 실패해도 성공으로 끝낸다")
	void learningFailureDoesNotFailProcessedRun() {
		when(processor.processNext(any())).thenReturn(Optional.of(record(ItemOutcome.SUCCEEDED)), Optional.empty());
		when(learning.run(eq(modelId), any())).thenThrow(new IllegalStateException("모델 오류"));

		assertThat(runner.run(TriggerType.SCHEDULE).status()).isEqualTo(RunStatus.SUCCEEDED);
	}

	@Test
	@DisplayName("설정의 최대 항목 수까지만 처리한다")
	void stopsAtMaxItems() {
		when(settings.get()).thenReturn(setting(true, modelId, null, 2));
		when(processor.processNext(any())).thenReturn(Optional.of(record(ItemOutcome.SUCCEEDED)));

		runner.run(TriggerType.MANUAL);

		verify(processor, times(2)).processNext(any());
	}

	@Test
	@DisplayName("항목 하나가 실패해도 계속 처리하고 성공하면 연속 실패 횟수를 되돌린다")
	void continuesAfterIsolatedFailures() {
		when(processor.processNext(any())).thenReturn(Optional.of(record(ItemOutcome.FAILED)),
			Optional.of(record(ItemOutcome.FAILED)), Optional.of(record(ItemOutcome.SUCCEEDED)),
			Optional.of(record(ItemOutcome.FAILED)), Optional.of(record(ItemOutcome.FAILED)), Optional.empty());

		RunResult result = runner.run(TriggerType.MANUAL);

		assertThat(result.status()).isEqualTo(RunStatus.SUCCEEDED);
		verify(processor, times(6)).processNext(any());
	}

	@Test
	@DisplayName("연속으로 실패하면 실행을 실패로 끝낸다")
	void failsOnConsecutiveFailures() {
		when(processor.processNext(any())).thenReturn(Optional.of(record(ItemOutcome.FAILED)));

		RunResult result = runner.run(TriggerType.MANUAL);

		assertThat(result.status()).isEqualTo(RunStatus.FAILED);
		verify(processor, times(3)).processNext(any());
		verify(recorder, times(3)).recordItem(any(), any());
		verify(recorder).finish(eq(runId), eq(RunStatus.FAILED), org.mockito.ArgumentMatchers.contains("연속 3건"));
	}

	@Test
	@DisplayName("연속 실패 한도는 설정으로 바꿀 수 있다")
	void consecutiveFailureLimitIsConfigurable() {
		runner = runnerWith(new CurationProperties(2, null, null));
		when(processor.processNext(any())).thenReturn(Optional.of(record(ItemOutcome.FAILED)));

		runner.run(TriggerType.MANUAL);

		verify(processor, times(2)).processNext(any());
		verify(recorder).finish(eq(runId), eq(RunStatus.FAILED), org.mockito.ArgumentMatchers.contains("연속 2건"));
	}

	@Test
	@DisplayName("모델을 쓸 수 없으면 항목을 선점하지 않고 실패한다")
	void failsWithoutClaimingWhenModelUnavailable() throws Exception {
		when(executor.open(modelId)).thenThrow(new IllegalStateException("모델 비활성"));

		RunResult result = runner.run(TriggerType.MANUAL);

		assertThat(result.status()).isEqualTo(RunStatus.FAILED);
		verify(recorder).finish(runId, RunStatus.FAILED, "모델 비활성");
		verify(processor, never()).processNext(any());
	}

	@Test
	@DisplayName("백그라운드 실행은 이력 id를 바로 돌려주고 본 처리를 실행 스레드에 맡긴다")
	void runsInBackground() {
		doAnswer(inv -> {
			((Runnable)inv.getArgument(0)).run();
			return null;
		}).when(runExecutor).execute(any());
		when(processor.processNext(any())).thenReturn(Optional.empty());

		UUID id = runner.runInBackground(TriggerType.MANUAL);

		assertThat(id).isEqualTo(runId);
		verify(runExecutor).execute(any());
		verify(recorder).finish(runId, RunStatus.SKIPPED, "처리할 항목이 없습니다");
	}

	@Test
	@DisplayName("백그라운드 실행도 건너뛰어야 하면 실행 스레드를 쓰지 않고 이력만 남긴다")
	void backgroundSkipDoesNotSubmit() {
		when(settings.get()).thenReturn(setting(false, modelId, null, 10));

		UUID id = runner.runInBackground(TriggerType.MANUAL);

		assertThat(id).isEqualTo(runId);
		verify(runExecutor, never()).execute(any());
		verify(recorder).finish(eq(runId), eq(RunStatus.SKIPPED), org.mockito.ArgumentMatchers.contains("꺼져"));
	}
}
