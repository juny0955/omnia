package dev.junyoung.omnia.agent.internal.repository;

import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.AGENT_;
import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.CREDENTIAL;
import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.PERMISSION;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.agent.Permission;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class AgentRepository {

	private final DSLContext dsl;

	public UUID insertAgent(String name, String description) {
		return dsl.insertInto(AGENT_)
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

	public boolean existsAgent(UUID agentId) {
		return dsl.fetchExists(AGENT_, AGENT_.ID.eq(agentId));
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

	/** 대상이 없으면 false. 이미 폐기된 건 폐기 시각을 유지한다. */
	public boolean revokeCredential(UUID credentialId, OffsetDateTime now) {
		return dsl.update(CREDENTIAL)
			.set(CREDENTIAL.REVOKED_AT, DSL.coalesce(CREDENTIAL.REVOKED_AT, now))
			.where(CREDENTIAL.ID.eq(credentialId))
			.execute() > 0;
	}
}
