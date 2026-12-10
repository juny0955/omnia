package dev.junyoung.omnia.agent;

import java.util.UUID;

public class AgentNotFoundException extends RuntimeException {

	public AgentNotFoundException(UUID agentId) {
		super("unknown agent: " + agentId);
	}
}
