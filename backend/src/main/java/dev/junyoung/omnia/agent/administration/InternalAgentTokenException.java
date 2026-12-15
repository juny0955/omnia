package dev.junyoung.omnia.agent.administration;

import java.util.UUID;

public class InternalAgentTokenException extends RuntimeException {

	public InternalAgentTokenException(UUID agentId) {
		super("internal agent does not use tokens: " + agentId);
	}
}
