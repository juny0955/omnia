package dev.junyoung.omnia.api.internal.controller;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.agent.machine.Machines;

import dev.junyoung.omnia.registry.AssetContent;
import dev.junyoung.omnia.registry.AssetReader;
import dev.junyoung.omnia.registry.AssetTarget;
import dev.junyoung.omnia.registry.AssetType;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/machine")
@RequiredArgsConstructor
class MachineSyncController {

	private final AssetReader assets;

	record Identity(UUID id, String name) {}
	record Summary(UUID id, AssetType type, String name, AssetTarget target, int version) {}

	@GetMapping("/me")
	Identity me(@AuthenticationPrincipal Machines.Machine machine) {
		return new Identity(machine.id(), machine.name());
	}

	@GetMapping("/assets")
	List<Summary> assets(@AuthenticationPrincipal Machines.Machine machine) {
		return Arrays.stream(AssetType.values()).flatMap(type -> assets.list(machine.id(), type).stream())
			.map(a -> new Summary(a.id(), a.type(), a.name(), a.target(), a.version())).toList();
	}

	@GetMapping("/assets/{id}")
	AssetContent asset(@AuthenticationPrincipal Machines.Machine machine, @PathVariable UUID id) {
		return assets.getById(machine.id(), id);
	}
}
