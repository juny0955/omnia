package dev.junyoung.omnia.curation.administration;

import java.util.UUID;

import dev.junyoung.omnia.agent.administration.AgentNotFoundException;

/** 큐레이션 설정과 도메인별 지침을 관리하고 수동으로 실행한다. */
public interface CurationAdministration {

	CurationTuning getTuning();

	void updateTuning(UpdateTuningCommand command);

	CurationSetting getSetting();

	/**
	 * 설정을 바꾼다. 외부 에이전트를 고르면 존재하고 활성이며 EXTERNAL이고 curation:process 권한이 있어야 한다.
	 * 모델이 실제로 있는지는 실행할 때 확인한다.
	 *
	 * @throws AgentNotFoundException 외부 에이전트가 없을 때
	 * @throws IllegalArgumentException 외부 에이전트의 조건이 맞지 않을 때
	 */
	void updateSetting(UpdateSettingCommand command);

	InstructionView getInstruction(InstructionDomain domain);

	/** 새 버전으로 쌓는다. 본문이 비어 있거나 너무 길면 거부한다. */
	InstructionView updateInstruction(InstructionDomain domain, String body);

	/** 기본 지침으로 되돌린다. 이미 기본이면 아무것도 쌓지 않는다. */
	InstructionView restoreInstruction(InstructionDomain domain);

	/** 실행을 시작하고 이력의 id를 바로 돌려준다. 끝나기를 기다리지 않으며, 꺼져 있거나 실행할 수 없으면 SKIPPED로 남는다. */
	UUID runNow();
}
