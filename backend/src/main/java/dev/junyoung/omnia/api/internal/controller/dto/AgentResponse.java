package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentSummary;

public record AgentResponse(
	UUID id,
	String name,
	String description,
	AgentType type,
	AgentStatus status,
	List<String> permissions,
	OffsetDateTime createdAt,
	UUID machineId
) {

	public static AgentResponse from(AgentSummary agent) {
		List<String> permissions = agent.permissions().stream().map(Permission::getValue).sorted().toList();
		return new AgentResponse(agent.id(), agent.name(), agent.description(), agent.type(), agent.status(), permissions,
			agent.createdAt(), agent.machineId());
	}
}
