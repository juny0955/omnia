package dev.junyoung.omnia.runtime.internal.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.agent.directory.AgentProfile;
import dev.junyoung.omnia.llm.models.LlmModels;
import dev.junyoung.omnia.runtime.internal.agent.AgentExecution;
import dev.junyoung.omnia.runtime.internal.agent.InternalAgent;
import dev.junyoung.omnia.runtime.administration.exception.ProfileNotFoundException;
import dev.junyoung.omnia.runtime.internal.model.ProfileConfig;
import dev.junyoung.omnia.runtime.internal.model.RunResult;
import dev.junyoung.omnia.runtime.internal.model.RunStart;
import dev.junyoung.omnia.runtime.internal.model.RunStatus;
import dev.junyoung.omnia.runtime.internal.model.TriggerType;
import dev.junyoung.omnia.runtime.internal.repository.ProfileRepository;
import lombok.extern.slf4j.Slf4j;

/**
 * 내부 에이전트 실행의 단일 진입점. 스케줄러·수동 호출 등 모든 트리거가 이 메서드를 부른다.
 * 같은 프로필의 실행도 동시에 여러 개 돌 수 있으므로, 같은 대상을 중복 처리하지 않게 하는 것은 각 에이전트의 몫이다.
 */
@Slf4j
@Service
public class AgentRunner {

	private final ProfileRepository profiles;
	private final RunRecorder recorder;
	private final AgentDirectory agents;
	private final LlmModels llmModels;
	private final Map<String, InternalAgent> implementations;

	public AgentRunner(ProfileRepository profiles, RunRecorder recorder, AgentDirectory agents, LlmModels llmModels,
		List<InternalAgent> implementations) {
		this.profiles = profiles;
		this.recorder = recorder;
		this.agents = agents;
		this.llmModels = llmModels;
		this.implementations = implementations.stream()
			.collect(Collectors.toMap(InternalAgent::kind, Function.identity()));
	}

	/**
	 * 실행이 끝날 때까지 호출한 스레드에서 처리하고 결과를 돌려준다. 건너뛰거나 실패해도 예외 대신 이력으로 남긴다.
	 *
	 * @param triggerId 수동 실행처럼 트리거 없이 실행하면 null
	 * @throws ProfileNotFoundException 프로필이 없을 때(이력 대상이 없으므로 기록하지 않는다)
	 */
	public RunResult run(UUID profileId, UUID triggerId, TriggerType triggerType) {
		ProfileConfig profile = profiles.find(profileId).orElseThrow(() -> new ProfileNotFoundException(profileId));
		UUID runId = recorder.start(new RunStart(profile.agentId(), profile.id(), triggerId, profile.kind(),
			triggerType, profile.llmModelId(), null, profile.promptAssetId(), null));

		InternalAgent implementation = implementations.get(profile.kind());
		Optional<String> unmet = unmetCondition(profile, implementation);
		return unmet.map(s -> finish(runId, RunStatus.SKIPPED, s))
			.orElseGet(() -> execute(runId, profile, implementation));
	}

	private RunResult execute(UUID runId, ProfileConfig profile, InternalAgent implementation) {
		try {
			var chatClient = llmModels.chatClient(profile.llmModelId());
			implementation.execute(new AgentExecution(runId, profile, chatClient, recorder));
			return finish(runId, RunStatus.SUCCEEDED, null);
		} catch (Exception e) {
			log.warn("에이전트 실행 실패: profile={}, run={}", profile.id(), runId, e);
			return finish(runId, RunStatus.FAILED, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
		}
	}

	private Optional<String> unmetCondition(ProfileConfig profile, InternalAgent implementation) {
		if (!profile.enabled())
			return Optional.of("비활성 프로필입니다");
		if (implementation == null)
			return Optional.of("지원하지 않는 종류입니다: " + profile.kind());
		Optional<AgentProfile> agent = agents.find(profile.agentId());
		if (agent.isEmpty())
			return Optional.of("에이전트를 찾을 수 없습니다");
		if (agent.get().type() != AgentType.INTERNAL)
			return Optional.of("내부 에이전트가 아닙니다");
		if (!agent.get().isActive())
			return Optional.of("비활성 에이전트입니다");
		if (!agent.get().hasPermission(implementation.requiredPermission()))
			return Optional.of("권한이 없습니다: " + implementation.requiredPermission().getValue());
		return Optional.empty();
	}

	private RunResult finish(UUID runId, RunStatus status, String message) {
		recorder.finish(runId, status, message);
		return new RunResult(runId, status);
	}
}
