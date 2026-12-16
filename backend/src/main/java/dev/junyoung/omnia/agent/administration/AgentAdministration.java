package dev.junyoung.omnia.agent.administration;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;

public interface AgentAdministration {

	UUID createAgent(AgentType type, String name, String description, Set<Permission> permissions);

	/** 외부 에이전트를 만든다. */
	default UUID createAgent(String name, String description, Set<Permission> permissions) {
		return createAgent(AgentType.EXTERNAL, name, description, permissions);
	}

	/** 모든 에이전트를 이름 순으로 돌려준다. */
	List<AgentSummary> listAgents();

	/**
	 * 이름·설명·권한·상태를 덮어쓴다.
	 *
	 * @throws AgentNotFoundException 에이전트가 없을 때
	 * @throws DuplicateAgentNameException 다른 에이전트가 같은 이름을 쓸 때
	 */
	void updateAgent(UUID agentId, String name, String description, Set<Permission> permissions, AgentStatus status);

	void setMachine(UUID agentId, UUID machineId);

	/**
	 * ttl이 null이면 만료 없는 토큰을 발급한다.
	 *
	 * @throws InternalAgentTokenException 내부 에이전트일 때
	 */
	IssuedToken issueToken(UUID agentId, Duration ttl);

	/**
	 * 만료·폐기된 것을 포함한 에이전트의 토큰을 최신순으로 돌려준다.
	 *
	 * @throws AgentNotFoundException 에이전트가 없을 때
	 */
	List<TokenSummary> listTokens(UUID agentId);

	/** 이미 폐기된 토큰은 그대로 둔다. */
	void revokeToken(UUID credentialId);
}
