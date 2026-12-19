package dev.junyoung.omnia.curation.internal.service;

import java.time.Duration;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

import org.springframework.stereotype.Service;

import dev.junyoung.omnia.decision.settings.DecisionSettings;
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
import dev.junyoung.omnia.curation.internal.processing.RoutingUnavailableException;
import dev.junyoung.omnia.curation.internal.repository.SettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 큐레이션 실행의 단일 진입점. 스케줄러와 수동 실행이 모두 이 클래스를 부른다.
 * 대기 항목이 없거나 최대 항목 수에 이를 때까지 항목을 하나씩 처리한다. 항목 하나가 실패해도 계속하지만,
 * 연속으로 실패하면 모델이나 지침 같은 공통 문제로 보고 실행을 실패로 끝낸다.
 * 같은 시각에 여러 실행이 돌 수 있으므로 같은 항목을 중복 처리하지 않게 하는 것은 선점의 몫이다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CurationRunner {

	private final SettingRepository settings;
	private final CurationRunRecorder recorder;
	private final AgentDirectory agents;
	private final CurationExecutor executor;
	private final InstructionService instructions;
	private final PromptTemplates templates;
	private final ItemProcessor processor;
	private final CurationTuningService tuning;
	private final DecisionSettings decisionSettings;
	private final ExecutorService curationRunExecutor;
	private final LearningStep learning;

	/** 실행이 끝날 때까지 호출한 스레드에서 처리한다. 건너뛰거나 실패해도 예외 대신 이력으로 남긴다. */
	public RunResult run(TriggerType triggerType) {
		return complete(begin(triggerType));
	}

	/** 실행을 기록하고 본 처리는 별도 스레드에서 돌린 뒤 이력의 id를 바로 돌려준다. */
	public UUID runInBackground(TriggerType triggerType) {
		Begun begun = begin(triggerType);
		if (begun.skipped() == null)
			curationRunExecutor.execute(() -> {
				try {
					complete(begun);
				} catch (RuntimeException e) {
					log.error("큐레이션 실행에 실패했습니다: run={}", begun.runId(), e);
				}
			});
		return begun.runId();
	}

	private RunResult complete(Begun begun) {
		return begun.skipped() != null ? begun.skipped() : execute(begun.runId(), begun.setting(), begun.instructions(), begun.tuning());
	}

	private Begun begin(TriggerType triggerType) {
		CurationSetting setting = settings.get();
		TuningSnapshot configured = tuning.snapshot();
		TuningSnapshot tuningSnapshot = new TuningSnapshot(decisionSettings.enabled() && configured.decisionEnabled(),
			configured.rejectBelow(), configured.domainThreshold(), configured.projectThreshold(),
			configured.maxConsecutiveFailures(), configured.maxChanges());
		boolean external = setting.agentId() != null;
		UUID agentId = external ? setting.agentId() : SystemAgent.ID;
		UUID runId = recorder.start(new RunStart(triggerType, agentId, external ? null : setting.llmModelId()));
		Optional<String> unmet = unmetCondition(setting);
		if (unmet.isPresent()) {
			recorder.finish(runId, RunStatus.SKIPPED, unmet.get());
			return new Begun(runId, setting, Map.of(), tuningSnapshot, new RunResult(runId, RunStatus.SKIPPED));
		}
		try {
			return new Begun(runId, setting, instructions.snapshot(), tuningSnapshot, null);
		} catch (Exception e) {
			return new Begun(runId, setting, Map.of(), tuningSnapshot, failed(runId, e));
		}
	}

	private Optional<String> unmetCondition(CurationSetting setting) {
		if (!setting.enabled())
			return Optional.of("큐레이션이 꺼져 있습니다");
		if (setting.agentId() != null)
			return Optional.of("외부 에이전트 실행은 아직 지원하지 않습니다");
		Optional<AgentProfile> agent = agents.find(SystemAgent.ID);
		if (agent.isEmpty())
			return Optional.of("시스템 에이전트를 찾을 수 없습니다");
		if (!agent.get().isActive())
			return Optional.of("비활성 시스템 에이전트입니다");
		if (!agent.get().hasPermission(Permission.CURATION_PROCESS))
			return Optional.of("권한이 없습니다: " + Permission.CURATION_PROCESS.getValue());
		return Optional.empty();
	}

	private RunResult execute(UUID runId, CurationSetting setting,
		Map<InstructionDomain, InstructionView> snapshot, TuningSnapshot tuningSnapshot) {
		try {
			CurationExecutor.Session session = executor.open(setting.llmModelId());
			if (session.model() != null)
				recorder.recordModel(runId, session.model());
			var projectSession = executor.openProject(setting.llmModelId());
			var used = EnumSet.noneOf(InstructionDomain.class);
			RunContext context = new RunContext(SystemAgent.ID, session, projectSession, (domain, otherDomain) -> {
				InstructionView instruction = snapshot.get(domain);
				String prompt = templates.compose(domain, instruction.body(), otherDomain);
				if (!used.contains(domain)) {
					recorder.recordInstruction(runId, domain, instruction.version());
					used.add(domain);
				}
				return prompt;
			}, Duration.ofSeconds(setting.itemTimeoutSeconds()), tuningSnapshot);
			boolean processed = processItems(runId, setting, context);
			processed |= learn(runId, setting, processed);
			return processed
				? finish(runId, RunStatus.SUCCEEDED, null)
				: finish(runId, RunStatus.SKIPPED, "처리할 항목이 없습니다");
		} catch (RoutingUnavailableException e) {
			recorder.recordItem(runId, e.item());
			return failed(runId, e);
		} catch (Exception e) {
			return failed(runId, e);
		}
	}

	private RunResult failed(UUID runId, Exception e) {
		log.warn("큐레이션 실행 실패: run={}", runId, e);
		return finish(runId, RunStatus.FAILED, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
	}

	/** 새 경험을 분석했으면 true. 항목을 이미 처리했다면 분석 실패가 실행 전체를 실패시키지 않는다. */
	private boolean learn(UUID runId, CurationSetting setting, boolean itemsProcessed) {
		try {
			var report = learning.run(setting.llmModelId(), Duration.ofSeconds(setting.itemTimeoutSeconds()));
			if (report.examined() > 0) {
				try {
					recorder.recordLearning(runId, report);
				} catch (RuntimeException e) {
					log.warn("메모리 학습 분석 결과 저장에 실패했다: run={}", runId, e);
				}
			}
			return report.analyzed();
		} catch (RuntimeException e) {
			if (!itemsProcessed)
				throw e;
			log.warn("메모리 학습 분석에 실패했다", e);
			return false;
		}
	}

	/** 하나라도 처리했으면 true. */
	private boolean processItems(UUID runId, CurationSetting setting, RunContext context) {
		int consecutiveFailures = 0;
		for (int processed = 0; processed < setting.maxItemsPerRun(); processed++) {
			Optional<ItemRecord> record = processor.processNext(context);
			if (record.isEmpty())
				return processed > 0;
			recorder.recordItem(runId, record.get());
			consecutiveFailures = record.get().outcome() == ItemOutcome.FAILED ? consecutiveFailures + 1 : 0;
			if (consecutiveFailures >= context.tuning().maxConsecutiveFailures())
				throw new IllegalStateException("항목 처리가 연속 " + consecutiveFailures + "건 실패해 중단했다");
		}
		return true;
	}

	private RunResult finish(UUID runId, RunStatus status, String message) {
		recorder.finish(runId, status, message);
		return new RunResult(runId, status);
	}

	/** skipped가 있으면 이미 끝난 실행이다. */
	private record Begun(UUID runId, CurationSetting setting, Map<InstructionDomain, InstructionView> instructions,
		TuningSnapshot tuning, RunResult skipped) {
	}
}
