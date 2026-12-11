package dev.junyoung.omnia.agent;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface AgentAdministration {

	UUID createAgent(String name, String description, Set<Permission> permissions);

	/** 모든 에이전트를 이름 순으로 돌려준다. */
	List<AgentSummary> listAgents();

	/** ttl이 null이면 만료 없는 토큰을 발급한다. */
	IssuedToken issueToken(UUID agentId, Duration ttl);

	/** 이미 폐기된 토큰은 그대로 둔다. */
	void revokeToken(UUID credentialId);
}
