package dev.junyoung.omnia.agent.directory;

import java.util.Optional;
import java.util.UUID;

/** 에이전트의 신원과 상태, 권한을 조회한다. 인증 토큰과는 무관하게 내부·외부 에이전트를 모두 찾는다. */
public interface AgentDirectory {

	Optional<AgentProfile> find(UUID agentId);
}
