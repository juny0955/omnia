package dev.junyoung.omnia.api.internal.security;

import java.util.List;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class AdminAuthenticationToken extends AbstractAuthenticationToken {

	static final String ROLE = "ADMIN";

	AdminAuthenticationToken() {
		super(List.of(new SimpleGrantedAuthority("ROLE_" + ROLE)));
		setAuthenticated(true);
	}

	@Override
	public Object getCredentials() {
		return null;
	}

	@Override
	public Object getPrincipal() {
		return "admin";
	}
}
