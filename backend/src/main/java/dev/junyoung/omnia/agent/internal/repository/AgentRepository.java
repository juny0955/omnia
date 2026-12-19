package dev.junyoung.omnia.agent.internal.repository;

import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.AGENT_;
import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.CREDENTIAL;
import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.PERMISSION;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentSummary;
import dev.junyoung.omnia.agent.administration.TokenSummary;
import dev.junyoung.omnia.agent.directory.AgentProfile;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class AgentRepository {

	private final DSLContext dsl;

	public UUID insertAgent(AgentType type, String name, String description) {
		return dsl.insertInto(AGENT_)
			.set(AGENT_.TYPE, type.name())
			.set(AGENT_.NAME, name)
			.set(AGENT_.DESCRIPTION, description)
			.returning(AGENT_.ID)
			.fetchSingle()
			.getId();
	}

	public void insertPermissions(UUID agentId, Set<Permission> permissions) {
		if (permissions.isEmpty()) {
			return;
		}
		dsl.batch(permissions.stream()
			.map(p -> dsl.insertInto(PERMISSION)
				.set(PERMISSION.AGENT_ID, agentId)
				.set(PERMISSION.PERMISSION_, p.getValue()))
			.toList()).execute();
	}

	/** 대상이 없으면 false. */
	public boolean updateAgent(UUID agentId, String name, String description, AgentStatus status, OffsetDateTime now) {
		return dsl.update(AGENT_)
			.set(AGENT_.NAME, name)
			.set(AGENT_.DESCRIPTION, description)
			.set(AGENT_.STATUS, status.name())
			.set(AGENT_.UPDATED_AT, now)
			.where(AGENT_.ID.eq(agentId))
			.execute() > 0;
	}

	public void setMachine(UUID agentId, UUID machineId) {
		dsl.update(AGENT_).set(AGENT_.MACHINE_ID, machineId).where(AGENT_.ID.eq(agentId)).execute();
	}

	public void deletePermissions(UUID agentId) {
		dsl.deleteFrom(PERMISSION)
			.where(PERMISSION.AGENT_ID.eq(agentId))
			.execute();
	}

	public List<AgentSummary> listAgents() {
		Map<UUID, Set<Permission>> permissions = dsl.select(PERMISSION.AGENT_ID, PERMISSION.PERMISSION_)
			.from(PERMISSION)
			.fetch().stream()
			.flatMap(r -> Permission.from(r.value2()).map(p -> Map.entry(r.value1(), p)).stream())
			.collect(Collectors.groupingBy(Map.Entry::getKey,
				Collectors.mapping(Map.Entry::getValue, Collectors.toSet())));
		return dsl.select(AGENT_.ID, AGENT_.NAME, AGENT_.DESCRIPTION, AGENT_.TYPE, AGENT_.STATUS, AGENT_.CREATED_AT, AGENT_.MACHINE_ID)
			.from(AGENT_)
			.orderBy(AGENT_.NAME)
			.fetch(r -> new AgentSummary(r.value1(), r.value2(), r.value3(), AgentType.valueOf(r.value4()), AgentStatus.valueOf(r.value5()),
				permissions.getOrDefault(r.value1(), Set.of()), r.value6(), r.value7()));
	}

	public Optional<AgentProfile> findProfile(UUID agentId) {
		Set<Permission> permissions = dsl.select(PERMISSION.PERMISSION_)
			.from(PERMISSION)
			.where(PERMISSION.AGENT_ID.eq(agentId))
			.fetch(PERMISSION.PERMISSION_).stream()
			.map(Permission::from)
			.flatMap(Optional::stream)
			.collect(Collectors.toUnmodifiableSet());
		return dsl.select(AGENT_.ID, AGENT_.NAME, AGENT_.TYPE, AGENT_.STATUS, AGENT_.MACHINE_ID)
			.from(AGENT_)
			.where(AGENT_.ID.eq(agentId))
			.fetchOptional(r -> new AgentProfile(r.value1(), r.value2(), AgentType.valueOf(r.value3()),
				AgentStatus.valueOf(r.value4()), permissions, r.value5()));
	}

	public Optional<AgentType> findType(UUID agentId) {
		return dsl.select(AGENT_.TYPE)
			.from(AGENT_)
			.where(AGENT_.ID.eq(agentId))
			.fetchOptional(r -> AgentType.valueOf(r.value1()));
	}

	public UUID insertCredential(UUID agentId, String tokenHash, OffsetDateTime expiresAt) {
		return dsl.insertInto(CREDENTIAL)
			.set(CREDENTIAL.AGENT_ID, agentId)
			.set(CREDENTIAL.TOKEN_HASH, tokenHash)
			.set(CREDENTIAL.EXPIRES_AT, expiresAt)
			.returning(CREDENTIAL.ID)
			.fetchSingle()
			.getId();
	}

	public List<TokenSummary> listCredentials(UUID agentId) {
		return dsl.select(CREDENTIAL.ID, CREDENTIAL.CREATED_AT, CREDENTIAL.EXPIRES_AT, CREDENTIAL.REVOKED_AT)
			.from(CREDENTIAL)
			.where(CREDENTIAL.AGENT_ID.eq(agentId))
			.orderBy(CREDENTIAL.CREATED_AT.desc(), CREDENTIAL.ID)
			.fetch(r -> new TokenSummary(r.value1(), r.value2(), r.value3(), r.value4()));
	}

	/** 대상이 없으면 false. 이미 폐기된 건 폐기 시각을 유지한다. */
	public boolean revokeCredential(UUID credentialId, OffsetDateTime now) {
		return dsl.update(CREDENTIAL)
			.set(CREDENTIAL.REVOKED_AT, DSL.coalesce(CREDENTIAL.REVOKED_AT, now))
			.where(CREDENTIAL.ID.eq(credentialId))
			.execute() > 0;
	}
}
