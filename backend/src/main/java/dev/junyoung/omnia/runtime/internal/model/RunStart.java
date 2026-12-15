package dev.junyoung.omnia.runtime.internal.model;

import java.util.UUID;

/** triggerId는 수동 실행처럼 트리거 없이 도는 실행이면 비운다. 모델·프롬프트 값은 실행 시작 시점에 고정한 값이며, 설정을 읽기 전에 끝나는 실행은 비운다. */
public record RunStart(UUID agentId, UUID profileId, UUID triggerId, String kind, TriggerType triggerType,
	UUID llmModelId, String model, UUID promptAssetId, Integer promptVersion) {

	/** 프로필 설정으로 시작하는 실행. 모델 식별자와 프롬프트 버전은 읽은 뒤에 따로 기록한다. */
	public static RunStart of(ProfileConfig profile, UUID triggerId, TriggerType triggerType) {
		return new RunStart(profile.agentId(), profile.id(), triggerId, profile.kind(), triggerType,
			profile.llmModelId(), null, profile.promptAssetId(), null);
	}
}
