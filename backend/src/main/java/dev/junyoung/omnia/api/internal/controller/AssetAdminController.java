package dev.junyoung.omnia.api.internal.controller;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import dev.junyoung.omnia.registry.*;
import dev.junyoung.omnia.agent.machine.Machines;
import dev.junyoung.omnia.agent.machine.MachineNotFoundException;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/assets")
@RequiredArgsConstructor
class AssetAdminController {
	private final AssetAdministration administration;
	private final Machines machines;

	record RegisterRequest(AssetType type, String name, AssetTarget target, String description, List<AssetFile> files) { }
	record FilesRequest(List<AssetFile> files) { }
	record IdResponse(UUID id) { }

	@GetMapping
	List<AssetSummary> list(@RequestParam(required = false) AssetType type) {
		return type == null ? Arrays.stream(AssetType.values()).flatMap(t -> administration.list(t).stream()).toList()
			: administration.list(type);
	}

	@PostMapping
	ResponseEntity<IdResponse> register(@RequestBody RegisterRequest request) {
		UUID id = administration.register(new RegisterAssetCommand(request.type(), request.name(), request.target(), request.description(), request.files()));
		return ResponseEntity.status(HttpStatus.CREATED).body(new IdResponse(id));
	}

	@DeleteMapping("/{assetId}")
	ResponseEntity<Void> delete(@PathVariable UUID assetId) {
		administration.delete(assetId);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/{assetId}/default")
	ResponseEntity<Void> setDefault(@PathVariable UUID assetId) {
		administration.setDefault(assetId, true);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{assetId}/default")
	ResponseEntity<Void> unsetDefault(@PathVariable UUID assetId) {
		administration.setDefault(assetId, false);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/{assetId}/versions")
	List<AssetVersionSummary> versions(@PathVariable UUID assetId) {
		return administration.listVersions(assetId);
	}

	@GetMapping("/{assetId}/versions/{version}")
	AssetVersionContent version(@PathVariable UUID assetId, @PathVariable int version) {
		return administration.getVersion(assetId, version);
	}

	@PostMapping("/{assetId}/versions")
	ResponseEntity<AssetPublishResult> publish(@PathVariable UUID assetId, @RequestBody FilesRequest request) {
		AssetPublishResult result = administration.publish(new PublishAssetCommand(assetId, request.files()));
		return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result);
	}

	@GetMapping("/{assetId}/access")
	List<AssetAccessGrant> access(@PathVariable UUID assetId) {
		return administration.listAccess(assetId);
	}

	@PutMapping("/{assetId}/access/{machineId}")
	ResponseEntity<Void> grant(@PathVariable UUID assetId, @PathVariable UUID machineId) {
		if (machines.find(machineId).isEmpty()) {
			throw new MachineNotFoundException(machineId);
		}
		administration.grantAccess(machineId, assetId);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{assetId}/access/{machineId}")
	ResponseEntity<Void> revoke(@PathVariable UUID assetId, @PathVariable UUID machineId) {
		administration.revokeAccess(machineId, assetId);
		return ResponseEntity.noContent().build();
	}
}
