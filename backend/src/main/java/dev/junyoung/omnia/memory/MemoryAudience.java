package dev.junyoung.omnia.memory;

import java.util.UUID;

public record MemoryAudience(UUID agentId, UUID projectId, UUID machineId, String tool) {
}
