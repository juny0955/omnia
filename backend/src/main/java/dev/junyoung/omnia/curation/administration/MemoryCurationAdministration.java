package dev.junyoung.omnia.curation.administration;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

public interface MemoryCurationAdministration {
	record Setting(boolean enabled, UUID llmModelId, String cron, String zone, int timeoutSeconds, OffsetDateTime updatedAt) {}
	record Run(UUID id, String triggerType, OffsetDateTime scheduledAt, UUID llmModelId, int timeoutSeconds,
		String status, String learningStatus, JsonNode learningResult, String learningError,
		String maintenanceStatus, JsonNode maintenanceResult, String maintenanceError, String errorMessage,
		OffsetDateTime startedAt, OffsetDateTime finishedAt) {}

	Setting getSetting();
	void updateSetting(UpdateMemoryCurationSetting command);
	UUID runNow();
	List<Run> listRuns(String status, Integer limit, Integer offset);
	Run getRun(UUID id);
}
