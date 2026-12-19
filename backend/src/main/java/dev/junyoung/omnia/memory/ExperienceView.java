package dev.junyoung.omnia.memory;

import java.util.UUID;

public record ExperienceView(UUID id, String type, String context, String observation, String feedback,
		UUID projectId, UUID taskId, UUID agentId) {
}
