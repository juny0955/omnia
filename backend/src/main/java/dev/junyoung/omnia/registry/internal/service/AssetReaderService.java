package dev.junyoung.omnia.registry.internal.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.registry.AssetContent;
import dev.junyoung.omnia.registry.AssetNotFoundException;
import dev.junyoung.omnia.registry.AssetReader;
import dev.junyoung.omnia.registry.AssetSummary;
import dev.junyoung.omnia.registry.AssetType;
import dev.junyoung.omnia.registry.AssetTarget;
import dev.junyoung.omnia.registry.internal.repository.AssetRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AssetReaderService implements AssetReader {

	private final AssetRepository repository;

	@Override
	public List<AssetSummary> list(UUID machineId, AssetType type) {
		requireArguments(machineId, type);
		return repository.listAccessibleSummaries(machineId, type);
	}

	@Override
	public AssetContent get(UUID machineId, AssetType type, String name, AssetTarget target) {
		requireArguments(machineId, type);
		if (name == null || target == null) {
			throw new IllegalArgumentException("name and target must not be null");
		}
		return repository.findAccessibleContent(machineId, type, name, target)
			.orElseThrow(() -> new AssetNotFoundException(type, name, target));
	}

	@Override
	public AssetContent getById(UUID machineId, UUID assetId) {
		if (machineId == null) {
			throw new IllegalArgumentException("machineId must not be null");
		}
		if (assetId == null) {
			throw new IllegalArgumentException("assetId must not be null");
		}
		return repository.findAccessibleContentById(machineId, assetId)
			.orElseThrow(() -> new AssetNotFoundException(assetId));
	}

	private static void requireArguments(UUID machineId, AssetType type) {
		if (machineId == null) {
			throw new IllegalArgumentException("machineId must not be null");
		}
		if (type == null) {
			throw new IllegalArgumentException("type must not be null");
		}
	}
}
