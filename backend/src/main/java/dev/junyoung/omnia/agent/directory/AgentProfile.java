package dev.junyoung.omnia.agent.directory;

import java.util.Set;
import java.util.UUID;

import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;

public record AgentProfile(UUID id, String name, AgentType type, AgentStatus status, Set<Permission> permissions, UUID machineId) {

	public AgentProfile(UUID id, String name, AgentType type, AgentStatus status, Set<Permission> permissions) {
		this(id, name, type, status, permissions, null);
	}

	public AgentProfile {
		permissions = Set.copyOf(permissions);
	}

	public boolean isActive() {
		return status == AgentStatus.ACTIVE;
	}

	public boolean hasPermission(Permission permission) {
		return permissions.contains(permission);
	}
}
