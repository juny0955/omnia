package dev.junyoung.omnia.memory.learning;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** kind는 SUPPORT·CONFLICT·EXCEPTION. memoryId는 대상 규칙이고 experienceIds는 그 근거 경험이다. */
public record LearningFinding(UUID id, String kind, UUID memoryId, String reason, List<UUID> experienceIds,
	OffsetDateTime createdAt) {
}
