package dev.junyoung.omnia.agent.internal.repository;

import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.AGENT_;
import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.CREDENTIAL;
import static dev.junyoung.omnia.agent.internal.persistence.jooq.Tables.PERMISSION;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.internal.domain.AgentAccess;
import dev.junyoung.omnia.agent.internal.domain.AgentStatus;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class AgentAccessRepository {

	private final DSLContext dsl;

	/** 만료·폐기·비활성 판정은 호출 측 몫이라 그대로 반환한다. */
	public Optional<AgentAccess> findByTokenHash(String tokenHash) {
		return dsl.select(AGENT_.ID, AGENT_.TYPE, AGENT_.STATUS, CREDENTIAL.EXPIRES_AT, CREDENTIAL.REVOKED_AT)
			.from(CREDENTIAL)
			.join(AGENT_).on(AGENT_.ID.eq(CREDENTIAL.AGENT_ID))
			.where(CREDENTIAL.TOKEN_HASH.eq(tokenHash))
			.fetchOptional()
			.map(r -> new AgentAccess(
				r.get(AGENT_.ID),
				AgentType.valueOf(r.get(AGENT_.TYPE)),
				AgentStatus.valueOf(r.get(AGENT_.STATUS)),
				r.get(CREDENTIAL.EXPIRES_AT),
				r.get(CREDENTIAL.REVOKED_AT),
				findPermissions(r.get(AGENT_.ID))));
	}

	private Set<Permission> findPermissions(UUID agentId) {
		return dsl.select(PERMISSION.PERMISSION_)
			.from(PERMISSION)
			.where(PERMISSION.AGENT_ID.eq(agentId))
			.fetch(PERMISSION.PERMISSION_).stream()
			.map(Permission::from)
			.flatMap(Optional::stream)
			.collect(Collectors.toUnmodifiableSet());
	}
}
