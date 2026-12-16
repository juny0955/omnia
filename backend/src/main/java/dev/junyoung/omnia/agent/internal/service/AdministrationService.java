package dev.junyoung.omnia.agent.internal.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.administration.AgentNotFoundException;
import dev.junyoung.omnia.agent.administration.AgentSummary;
import dev.junyoung.omnia.agent.administration.CredentialNotFoundException;
import dev.junyoung.omnia.agent.administration.DuplicateAgentNameException;
import dev.junyoung.omnia.agent.administration.InternalAgentTokenException;
import dev.junyoung.omnia.agent.administration.IssuedToken;
import dev.junyoung.omnia.agent.administration.TokenSummary;
import dev.junyoung.omnia.agent.internal.repository.AgentRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdministrationService implements AgentAdministration {

	private static final int NAME_MAX_LENGTH = 100;
	private static final int TOKEN_BYTES = 32;
	private static final String TOKEN_PREFIX = "omn_";
	private static final SecureRandom RANDOM = new SecureRandom();

	private final AgentRepository repository;
	private final Clock clock;
	private final dev.junyoung.omnia.agent.machine.Machines machines;

	@Override
	@Transactional
	public UUID createAgent(AgentType type, String name, String description, Set<Permission> permissions) {
		if (type == null) {
			throw new IllegalArgumentException("type must not be null");
		}
		requireValidName(name);
		UUID agentId;
		try {
			agentId = repository.insertAgent(type, name, description);
		} catch (DuplicateKeyException e) {
			throw new DuplicateAgentNameException(name);
		}
		repository.insertPermissions(agentId, permissions);
		return agentId;
	}

	@Override
	@Transactional
	public void updateAgent(UUID agentId, String name, String description, Set<Permission> permissions,
		AgentStatus status) {
		requireValidName(name);
		if (permissions == null || status == null) {
			throw new IllegalArgumentException("permissions and status must not be null");
		}
		try {
			if (!repository.updateAgent(agentId, name, description, status, OffsetDateTime.now(clock))) {
				throw new AgentNotFoundException(agentId);
			}
		} catch (DuplicateKeyException e) {
			throw new DuplicateAgentNameException(name);
		}
		repository.deletePermissions(agentId);
		repository.insertPermissions(agentId, permissions);
	}

	@Override
	@Transactional
	public void setMachine(UUID agentId, UUID machineId) {
		if (repository.findType(agentId).isEmpty()) throw new AgentNotFoundException(agentId);
		if (machineId != null && machines.find(machineId).isEmpty()) throw new dev.junyoung.omnia.agent.machine.MachineNotFoundException(machineId);
		repository.setMachine(agentId, machineId);
	}

	@Override
	@Transactional(readOnly = true)
	public List<AgentSummary> listAgents() {
		return repository.listAgents();
	}

	@Override
	@Transactional
	public IssuedToken issueToken(UUID agentId, Duration ttl) {
		if (ttl != null && (ttl.isZero() || ttl.isNegative())) {
			throw new IllegalArgumentException("ttl must be positive");
		}
		AgentType type = repository.findType(agentId).orElseThrow(() -> new AgentNotFoundException(agentId));
		if (type == AgentType.INTERNAL) {
			throw new InternalAgentTokenException(agentId);
		}
		String token = newToken();
		OffsetDateTime expiresAt = ttl == null ? null : OffsetDateTime.now(clock).plus(ttl);
		UUID credentialId = repository.insertCredential(agentId, TokenHasher.sha256(token), expiresAt);
		return new IssuedToken(credentialId, token, expiresAt);
	}

	@Override
	@Transactional(readOnly = true)
	public List<TokenSummary> listTokens(UUID agentId) {
		if (repository.findType(agentId).isEmpty()) {
			throw new AgentNotFoundException(agentId);
		}
		return repository.listCredentials(agentId);
	}

	@Override
	@Transactional
	public void revokeToken(UUID credentialId) {
		if (!repository.revokeCredential(credentialId, OffsetDateTime.now(clock))) {
			throw new CredentialNotFoundException(credentialId);
		}
	}

	private static void requireValidName(String name) {
		if (name == null || name.isBlank() || name.length() > NAME_MAX_LENGTH) {
			throw new IllegalArgumentException("name must be 1-" + NAME_MAX_LENGTH + " characters");
		}
	}

	private static String newToken() {
		byte[] bytes = new byte[TOKEN_BYTES];
		RANDOM.nextBytes(bytes);
		return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
