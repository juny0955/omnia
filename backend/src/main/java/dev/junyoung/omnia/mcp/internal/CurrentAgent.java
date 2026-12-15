package dev.junyoung.omnia.mcp.internal;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;

public final class CurrentAgent {

	private CurrentAgent() {
	}

	public static AuthenticatedAgent get() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedAgent agent) {
			return agent;
		}
		throw new IllegalStateException("인증된 에이전트가 없다");
	}
}
