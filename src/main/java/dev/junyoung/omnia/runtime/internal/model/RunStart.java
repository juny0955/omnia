package dev.junyoung.omnia.runtime.internal.model;

import java.util.UUID;

/** 모델·프롬프트 값은 실행 시작 시점에 고정한 값이며, 설정을 읽기 전에 끝나는 실행은 비운다. */
public record RunStart(UUID agentId, UUID profileId, String kind, TriggerType triggerType, UUID llmModelId, String model,
					   UUID promptAssetId, Integer promptVersion) {
}
