package dev.junyoung.omnia.api.internal.security;

import java.util.stream.Stream;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;

class AgentAuthenticationToken extends AbstractAuthenticationToken {

	static final String ROLE = "AGENT";

	private final AuthenticatedAgent agent;

	AgentAuthenticationToken(AuthenticatedAgent agent) {
		super(Stream.concat(
				Stream.of("ROLE_" + ROLE),
				agent.permissions().stream().map(Permission::getValue)
			).map(SimpleGrantedAuthority::new)
			.toList());
		this.agent = agent;
		setAuthenticated(true);
	}

	@Override
	public Object getCredentials() {
		return null;
	}

	@Override
	public AuthenticatedAgent getPrincipal() {
		return agent;
	}
}
