package dev.junyoung.omnia.agent.internal.repository;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;

public record AgentAccess(
	UUID agentId,
	AgentType type,
	AgentStatus status,
	OffsetDateTime expiresAt,
	OffsetDateTime revokedAt,
	Set<Permission> permissions
) {
}
