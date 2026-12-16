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
	public List<AssetSummary> list(UUID agentId, AssetType type) {
		requireArguments(agentId, type);
		return repository.listAccessibleSummaries(agentId, type);
	}

	@Override
	public AssetContent get(UUID agentId, AssetType type, String name, AssetTarget target) {
		requireArguments(agentId, type);
		if (name == null || target == null) {
			throw new IllegalArgumentException("name and target must not be null");
		}
		return repository.findAccessibleContent(agentId, type, name, target)
			.orElseThrow(() -> new AssetNotFoundException(type, name, target));
	}

	@Override
	public AssetContent getById(UUID agentId, UUID assetId) {
		if (agentId == null) {
			throw new IllegalArgumentException("agentId must not be null");
		}
		if (assetId == null) {
			throw new IllegalArgumentException("assetId must not be null");
		}
		return repository.findAccessibleContentById(agentId, assetId)
			.orElseThrow(() -> new AssetNotFoundException(assetId));
	}

	private static void requireArguments(UUID agentId, AssetType type) {
		if (agentId == null) {
			throw new IllegalArgumentException("agentId must not be null");
		}
		if (type == null) {
			throw new IllegalArgumentException("type must not be null");
		}
	}
}
