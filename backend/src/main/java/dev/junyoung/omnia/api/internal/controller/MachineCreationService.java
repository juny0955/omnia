package dev.junyoung.omnia.api.internal.controller;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import dev.junyoung.omnia.agent.machine.Machines;
import dev.junyoung.omnia.registry.AssetAdministration;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class MachineCreationService {
	private final Machines machines;
	private final AssetAdministration assets;

	@Transactional
	public UUID create(String name, String description) {
		UUID id = machines.create(name, description);
		assets.grantDefaultAccess(id);
		return id;
	}
}
