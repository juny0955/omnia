package dev.junyoung.omnia.api.internal.controller;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.administration.IssuedToken;
import dev.junyoung.omnia.api.internal.controller.dto.AgentResponse;
import dev.junyoung.omnia.api.internal.controller.dto.CreateAgentRequest;
import dev.junyoung.omnia.api.internal.controller.dto.CreateAgentResponse;
import dev.junyoung.omnia.api.internal.controller.dto.IssueTokenRequest;
import dev.junyoung.omnia.api.internal.controller.dto.IssueTokenResponse;
import dev.junyoung.omnia.api.internal.controller.dto.TokenResponse;
import dev.junyoung.omnia.api.internal.controller.dto.UpdateAgentRequest;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@org.springframework.transaction.annotation.Transactional
class AgentAdminController {

	private final AgentAdministration administration;

	@PostMapping("/agents")
	ResponseEntity<CreateAgentResponse> createAgent(@RequestBody CreateAgentRequest request) {
		UUID id = administration.createAgent(toType(request.type()), request.name(), request.description(),
			toPermissions(request.permissions()));
		return ResponseEntity.status(HttpStatus.CREATED).body(new CreateAgentResponse(id));
	}

	@GetMapping("/agents")
	List<AgentResponse> listAgents() {
		return administration.listAgents().stream().map(AgentResponse::from).toList();
	}

	@PutMapping("/agents/{agentId}")
	ResponseEntity<Void> updateAgent(@PathVariable UUID agentId, @RequestBody UpdateAgentRequest request) {
		if (request.permissions() == null) {
			throw new IllegalArgumentException("permissions must not be null");
		}
		administration.updateAgent(agentId, request.name(), request.description(),
			toPermissions(request.permissions()), toStatus(request.status()));
		administration.setMachine(agentId, request.machineId());
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/agents/{agentId}/tokens")
	ResponseEntity<IssueTokenResponse> issueToken(
		@PathVariable UUID agentId, @RequestBody(required = false) IssueTokenRequest request) {
		Long seconds = request == null ? null : request.expiresInSeconds();
		Duration ttl = seconds == null ? null : Duration.ofSeconds(seconds);
		IssuedToken issued = administration.issueToken(agentId, ttl);
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(new IssueTokenResponse(issued.credentialId(), issued.token(), issued.expiresAt()));
	}

	@GetMapping("/agents/{agentId}/tokens")
	List<TokenResponse> listTokens(@PathVariable UUID agentId) {
		return administration.listTokens(agentId).stream().map(TokenResponse::from).toList();
	}

	@DeleteMapping("/tokens/{credentialId}")
	ResponseEntity<Void> revokeToken(@PathVariable UUID credentialId) {
		administration.revokeToken(credentialId);
		return ResponseEntity.noContent().build();
	}

	private AgentType toType(String value) {
		if (value == null) {
			return AgentType.EXTERNAL;
		}
		try {
			return AgentType.valueOf(value);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("unknown agent type: " + value);
		}
	}

	private AgentStatus toStatus(String value) {
		if (value == null) {
			throw new IllegalArgumentException("status must not be null");
		}
		try {
			return AgentStatus.valueOf(value);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("unknown agent status: " + value);
		}
	}

	private Set<Permission> toPermissions(List<String> values) {
		if (values == null) {
			return Set.of();
		}
		return values.stream()
			.map(value -> Permission.from(value)
				.orElseThrow(() -> new IllegalArgumentException("unknown permission: " + value)))
			.collect(Collectors.toUnmodifiableSet());
	}
}
