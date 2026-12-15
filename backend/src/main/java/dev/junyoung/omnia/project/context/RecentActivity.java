package dev.junyoung.omnia.project.context;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public record RecentActivity(UUID id, String subjectType, UUID subjectId, String action, UUID agentId,
	Map<String, Object> payload, OffsetDateTime createdAt) {
}
