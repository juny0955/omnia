package dev.junyoung.omnia.agent.administration;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;

public record AgentSummary(
	UUID id,
	String name,
	String description,
	AgentType type,
	AgentStatus status,
	Set<Permission> permissions,
	OffsetDateTime createdAt,
	UUID machineId
) {

	public AgentSummary {
		permissions = Set.copyOf(permissions);
	}
}
