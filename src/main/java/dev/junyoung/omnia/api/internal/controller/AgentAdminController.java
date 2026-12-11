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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.agent.AgentAdministration;
import dev.junyoung.omnia.agent.IssuedToken;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.api.internal.controller.dto.AgentResponse;
import dev.junyoung.omnia.api.internal.controller.dto.CreateAgentRequest;
import dev.junyoung.omnia.api.internal.controller.dto.CreateAgentResponse;
import dev.junyoung.omnia.api.internal.controller.dto.IssueTokenRequest;
import dev.junyoung.omnia.api.internal.controller.dto.IssueTokenResponse;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
class AgentAdminController {

	private final AgentAdministration administration;

	@PostMapping("/agents")
	ResponseEntity<CreateAgentResponse> createAgent(@RequestBody CreateAgentRequest request) {
		UUID id = administration.createAgent(request.name(), request.description(), toPermissions(request.permissions()));
		return ResponseEntity.status(HttpStatus.CREATED).body(new CreateAgentResponse(id));
	}

	@GetMapping("/agents")
	List<AgentResponse> listAgents() {
		return administration.listAgents().stream().map(AgentResponse::from).toList();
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

	@DeleteMapping("/tokens/{credentialId}")
	ResponseEntity<Void> revokeToken(@PathVariable UUID credentialId) {
		administration.revokeToken(credentialId);
		return ResponseEntity.noContent().build();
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
