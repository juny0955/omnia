package dev.junyoung.omnia.api.internal.security;

import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import dev.junyoung.omnia.agent.machine.Machines;

class MachineAuthenticationToken extends AbstractAuthenticationToken {
	private final Machines.Machine machine;
	MachineAuthenticationToken(Machines.Machine machine) {
		super(List.of(new SimpleGrantedAuthority("ROLE_MACHINE")));
		this.machine = machine;
		setAuthenticated(true);
	}
	@Override public Object getCredentials() { return null; }
	@Override public Machines.Machine getPrincipal() { return machine; }
}
