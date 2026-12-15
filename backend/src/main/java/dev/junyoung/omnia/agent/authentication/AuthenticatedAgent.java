package dev.junyoung.omnia.agent.authentication;

import java.util.Set;
import java.util.UUID;

import dev.junyoung.omnia.agent.Permission;

public record AuthenticatedAgent(UUID agentId, Set<Permission> permissions) {

	public AuthenticatedAgent {
		permissions = Set.copyOf(permissions);
	}
}
