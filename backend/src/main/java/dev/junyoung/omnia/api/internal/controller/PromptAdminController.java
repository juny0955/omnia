package dev.junyoung.omnia.api.internal.controller;

import java.util.List;
import java.util.Map;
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

import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.administration.AgentNotFoundException;
import dev.junyoung.omnia.agent.administration.AgentSummary;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.api.internal.controller.dto.PromptAccessResponse;
import dev.junyoung.omnia.api.internal.controller.dto.PromptResponse;
import dev.junyoung.omnia.api.internal.controller.dto.PromptVersionDetailResponse;
import dev.junyoung.omnia.api.internal.controller.dto.PromptVersionResponse;
import dev.junyoung.omnia.api.internal.controller.dto.PublishPromptRequest;
import dev.junyoung.omnia.api.internal.controller.dto.PublishPromptResponse;
import dev.junyoung.omnia.api.internal.controller.dto.RegisterPromptRequest;
import dev.junyoung.omnia.api.internal.controller.dto.RegisterPromptResponse;
import dev.junyoung.omnia.registry.AssetAdministration;
import dev.junyoung.omnia.registry.AssetPublishResult;
import dev.junyoung.omnia.registry.AssetType;
import dev.junyoung.omnia.registry.PublishAssetCommand;
import dev.junyoung.omnia.registry.RegisterAssetCommand;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/prompts")
@RequiredArgsConstructor
class PromptAdminController {

	private final AssetAdministration administration;
	private final AgentAdministration agentAdministration;
	private final AgentDirectory agentDirectory;

	@PostMapping
	ResponseEntity<RegisterPromptResponse> register(@RequestBody RegisterPromptRequest request) {
		UUID id = administration.register(
			new RegisterAssetCommand(AssetType.PROMPT, request.name(), request.description(), request.body()));
		return ResponseEntity.status(HttpStatus.CREATED).body(new RegisterPromptResponse(id));
	}

	@GetMapping
	List<PromptResponse> list() {
		return administration.list(AssetType.PROMPT).stream().map(PromptResponse::from).toList();
	}

	@GetMapping("/{assetId}/versions")
	List<PromptVersionResponse> listVersions(@PathVariable UUID assetId) {
		return administration.listVersions(assetId).stream().map(PromptVersionResponse::from).toList();
	}

	@GetMapping("/{assetId}/versions/{version}")
	PromptVersionDetailResponse getVersion(@PathVariable UUID assetId, @PathVariable int version) {
		return PromptVersionDetailResponse.from(administration.getVersion(assetId, version));
	}

	/** 새 버전을 만들면 201, 최신 버전과 본문이 같아 만들지 않으면 200. */
	@PostMapping("/{assetId}/versions")
	ResponseEntity<PublishPromptResponse> publish(
		@PathVariable UUID assetId, @RequestBody PublishPromptRequest request) {
		AssetPublishResult result = administration.publish(new PublishAssetCommand(assetId, request.body()));
		HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
		return ResponseEntity.status(status).body(new PublishPromptResponse(result.version(), result.created()));
	}

	@GetMapping("/{assetId}/access")
	List<PromptAccessResponse> listAccess(@PathVariable UUID assetId) {
		Map<UUID, String> names = agentAdministration.listAgents().stream()
			.collect(Collectors.toMap(AgentSummary::id, AgentSummary::name));
		return administration.listAccess(assetId).stream()
			.map(grant -> new PromptAccessResponse(grant.agentId(), names.get(grant.agentId()), grant.grantedAt()))
			.toList();
	}

	@PutMapping("/{assetId}/access/{agentId}")
	ResponseEntity<Void> grantAccess(@PathVariable UUID assetId, @PathVariable UUID agentId) {
		if (agentDirectory.find(agentId).isEmpty()) {
			throw new AgentNotFoundException(agentId);
		}
		administration.grantAccess(agentId, assetId);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{assetId}/access/{agentId}")
	ResponseEntity<Void> revokeAccess(@PathVariable UUID assetId, @PathVariable UUID agentId) {
		administration.revokeAccess(agentId, assetId);
		return ResponseEntity.noContent().build();
	}
}
