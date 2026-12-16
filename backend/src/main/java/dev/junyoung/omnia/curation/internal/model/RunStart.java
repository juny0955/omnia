package dev.junyoung.omnia.curation.internal.model;

import java.util.UUID;

/** agentId는 처리자로 쓸 에이전트이고, llmModelId는 내장 실행에서만 채운다. 모델 식별자는 첫 항목을 처리한 뒤 따로 기록한다. */
public record RunStart(TriggerType triggerType, UUID agentId, UUID llmModelId) {
}
