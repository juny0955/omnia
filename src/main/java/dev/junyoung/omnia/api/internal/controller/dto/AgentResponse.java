package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.agent.AgentSummary;
import dev.junyoung.omnia.agent.Permission;

public record AgentResponse(
	UUID id,
	String name,
	String description,
	String status,
	List<String> permissions,
	OffsetDateTime createdAt
) {

	public static AgentResponse from(AgentSummary agent) {
		List<String> permissions = agent.permissions().stream().map(Permission::getValue).sorted().toList();
		return new AgentResponse(agent.id(), agent.name(), agent.description(), agent.status(), permissions,
			agent.createdAt());
	}
}
