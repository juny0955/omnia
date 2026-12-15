package dev.junyoung.omnia.agent.internal.service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.authentication.AgentAuthentication;
import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;
import dev.junyoung.omnia.agent.internal.repository.AgentAccess;
import dev.junyoung.omnia.agent.internal.repository.AgentAccessRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthenticationService implements AgentAuthentication {

	private final AgentAccessRepository repository;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public Optional<AuthenticatedAgent> authenticate(String rawToken) {
		if (rawToken == null || rawToken.isBlank()) {
			return Optional.empty();
		}
		OffsetDateTime now = OffsetDateTime.now(clock);
		return repository.findByTokenHash(TokenHasher.sha256(rawToken))
			.filter(access -> isUsable(access, now))
			.map(access -> new AuthenticatedAgent(access.agentId(), access.permissions()));
	}

	private boolean isUsable(AgentAccess access, OffsetDateTime now) {
		return access.type() == AgentType.EXTERNAL
			&& access.status() == AgentStatus.ACTIVE
			&& access.revokedAt() == null
			&& (access.expiresAt() == null || access.expiresAt().isAfter(now));
	}
}
