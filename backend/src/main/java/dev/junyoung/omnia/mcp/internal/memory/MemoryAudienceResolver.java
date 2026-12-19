package dev.junyoung.omnia.mcp.internal.memory;

import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.administration.AgentSummary;
import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.memory.MemoryAudience;
import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.TaskNotFoundException;
import dev.junyoung.omnia.project.core.ProjectReader;
import dev.junyoung.omnia.project.task.TaskReader;
import lombok.RequiredArgsConstructor;

/** 규칙을 볼 수 있는 대상을 서버가 아는 에이전트 정보로만 만든다. 호출자가 보낸 machine·tool은 받지 않는다. */
@Component
@RequiredArgsConstructor
public class MemoryAudienceResolver {

	private final AgentDirectory directory;
	private final AgentAdministration agents;
	private final ProjectReader projects;
	private final TaskReader tasks;

	/** 에이전트, 프로젝트·작업의 존재와 관계, project:read 중 하나라도 확인하지 못하면 예외를 던진다. */
	public MemoryAudience resolve(AuthenticatedAgent caller, UUID projectId, UUID taskId) {
		var profile = directory.find(caller.agentId()).filter(p -> p.isActive())
			.orElseThrow(() -> new AccessDeniedException("활성 에이전트가 아니다"));
		if (projectId == null && taskId != null) {
			throw new IllegalArgumentException("taskId에는 projectId가 필요하다.");
		}
		if (projectId != null) {
			if (!profile.hasPermission(Permission.PROJECT_READ)) {
				throw new AccessDeniedException("project:read 권한이 필요하다");
			}
			projects.get(projectId).orElseThrow(() -> new ProjectNotFoundException(projectId));
			if (taskId != null && tasks.get(taskId).filter(t -> projectId.equals(t.projectId())).isEmpty()) {
				throw new TaskNotFoundException(taskId);
			}
		}
		// tool은 서버에 신뢰할 수 있는 값이 없어 항상 null이다. 에이전트를 찾지 못하면 거부한다.
		UUID machineId = agents.listAgents().stream().filter(a -> a.id().equals(caller.agentId()))
			.map(AgentSummary::machineId).findFirst()
			.orElseThrow(() -> new AccessDeniedException("에이전트 정보를 확인할 수 없다"));
		return new MemoryAudience(caller.agentId(), projectId, machineId, null);
	}
}
