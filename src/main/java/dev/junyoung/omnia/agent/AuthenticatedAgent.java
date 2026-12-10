package dev.junyoung.omnia.agent;

import java.util.Set;
import java.util.UUID;

public record AuthenticatedAgent(UUID agentId, Set<Permission> permissions) {

	public AuthenticatedAgent {
		permissions = Set.copyOf(permissions);
	}
}
