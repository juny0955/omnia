package dev.junyoung.omnia.agent;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

/** status는 ACTIVE 또는 DISABLED이다. */
public record AgentSummary(
	UUID id,
	String name,
	String description,
	AgentType type,
	String status,
	Set<Permission> permissions,
	OffsetDateTime createdAt
) {

	public AgentSummary {
		permissions = Set.copyOf(permissions);
	}
}
