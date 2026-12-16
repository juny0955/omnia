package dev.junyoung.omnia.curation.administration;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 큐레이션 설정. agentId가 null이면 Omnia가 LLM을 직접 호출하는 내장 실행이고, cron이 null이면 수동 실행만 된다.
 */
public record CurationSetting(boolean enabled, UUID llmModelId, UUID agentId, String cron, String zone,
	int maxItemsPerRun, int itemTimeoutSeconds, OffsetDateTime updatedAt) {
}
