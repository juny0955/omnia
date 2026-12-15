package dev.junyoung.omnia.agent.authentication;

import java.util.Optional;

public interface AgentAuthentication {

	/** 유효한 토큰이면 에이전트를, 없거나 만료·폐기·비활성이면 빈 값을 반환한다. */
	Optional<AuthenticatedAgent> authenticate(String rawToken);
}
