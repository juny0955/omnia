package dev.junyoung.omnia.api.internal.controller;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import dev.junyoung.omnia.agent.administration.IssuedToken;
import dev.junyoung.omnia.agent.administration.TokenSummary;
import dev.junyoung.omnia.agent.machine.Machines;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/machines")
@RequiredArgsConstructor
class MachineAdminController {
	private final Machines machines;
	private final MachineCreationService machineCreationService;
	record Request(String name, String description, String status) {}
	record Id(UUID id) {}
	record TokenRequest(Long expiresInSeconds) {}
	@GetMapping List<Machines.Machine> list() { return machines.list(); }
	@PostMapping ResponseEntity<Id> create(@RequestBody Request request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(new Id(machineCreationService.create(request.name(), request.description())));
	}
	@PutMapping("/{id}") ResponseEntity<Void> update(@PathVariable UUID id, @RequestBody Request request) {
		machines.update(id, request.name(), request.description(), request.status()); return ResponseEntity.noContent().build();
	}
	@GetMapping("/{id}/tokens") List<TokenSummary> tokens(@PathVariable UUID id) { return machines.listTokens(id); }
	@PostMapping("/{id}/tokens") ResponseEntity<IssuedToken> issue(@PathVariable UUID id, @RequestBody(required = false) TokenRequest request) {
		Long seconds = request == null ? null : request.expiresInSeconds();
		return ResponseEntity.status(HttpStatus.CREATED).body(machines.issueToken(id, seconds == null ? null : Duration.ofSeconds(seconds)));
	}
	@DeleteMapping("/tokens/{id}") ResponseEntity<Void> revoke(@PathVariable UUID id) { machines.revokeToken(id); return ResponseEntity.noContent().build(); }
}
