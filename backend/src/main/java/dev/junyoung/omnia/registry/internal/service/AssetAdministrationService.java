package dev.junyoung.omnia.registry.internal.service;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.registry.AssetAccessGrant;
import dev.junyoung.omnia.registry.AssetAdministration;
import dev.junyoung.omnia.registry.AssetNotFoundException;
import dev.junyoung.omnia.registry.AssetPublishResult;
import dev.junyoung.omnia.registry.AssetRules;
import dev.junyoung.omnia.registry.AssetSummary;
import dev.junyoung.omnia.registry.AssetType;
import dev.junyoung.omnia.registry.AssetVersionContent;
import dev.junyoung.omnia.registry.AssetVersionSummary;
import dev.junyoung.omnia.registry.DuplicateAssetException;
import dev.junyoung.omnia.registry.PublishAssetCommand;
import dev.junyoung.omnia.registry.RegisterAssetCommand;
import dev.junyoung.omnia.registry.internal.repository.AssetRepository;
import dev.junyoung.omnia.registry.internal.repository.AssetRepository.LatestVersion;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AssetAdministrationService implements AssetAdministration {

	private final AssetRepository repository;

	@Override
	@Transactional
	public UUID register(RegisterAssetCommand command) {
		UUID assetId;
		try {
			assetId = repository.insertAsset(command.type(), command.name(), command.target(), command.description());
		} catch (DuplicateKeyException e) {
			throw new DuplicateAssetException(command.type(), command.name(), command.target());
		}
		repository.insertVersion(assetId, 1, command.files());
		return assetId;
	}

	@Override
	@Transactional
	public void delete(UUID assetId) {
		if (repository.deleteAsset(assetId) == 0) {
			throw new AssetNotFoundException(assetId);
		}
	}

	@Override
	@Transactional(readOnly = true)
	public List<AssetSummary> list(AssetType type) {
		if (type == null) {
			throw new IllegalArgumentException("type must not be null");
		}
		return repository.listSummaries(type);
	}

	@Override
	@Transactional(readOnly = true)
	public List<AssetVersionSummary> listVersions(UUID assetId) {
		requireAsset(assetId);
		return repository.listVersions(assetId);
	}

	@Override
	@Transactional(readOnly = true)
	public AssetVersionContent getVersion(UUID assetId, int version) {
		return repository.findVersion(assetId, version)
			.orElseThrow(() -> new AssetNotFoundException(assetId, version));
	}

	@Override
	@Transactional
	public AssetPublishResult publish(PublishAssetCommand command) {
		UUID assetId = command.assetId();
		var kind = repository.findKind(assetId).orElseThrow(() -> new AssetNotFoundException(assetId));
		AssetRules.validateTypeFiles(kind.type(), kind.target(), command.files());
		LatestVersion latest = repository.findLatestVersion(assetId).orElseThrow();
		if (latest.files().equals(command.files())) {
			return new AssetPublishResult(latest.version(), false);
		}
		int next = latest.version() + 1;
		repository.insertVersion(assetId, next, command.files());
		repository.touchAsset(assetId);
		return new AssetPublishResult(next, true);
	}

	@Override
	@Transactional(readOnly = true)
	public List<AssetAccessGrant> listAccess(UUID assetId) {
		requireAsset(assetId);
		return repository.listAccess(assetId);
	}

	@Override
	@Transactional
	public void grantAccess(UUID machineId, UUID assetId) {
		requireAsset(assetId);
		repository.insertAccess(requireAgent(machineId), assetId);
	}

	@Override
	@Transactional
	public void revokeAccess(UUID machineId, UUID assetId) {
		requireAsset(assetId);
		repository.deleteAccess(requireAgent(machineId), assetId);
	}

	@Override
	@Transactional
	public void setDefault(UUID assetId, boolean isDefault) {
		if (repository.setDefault(assetId, isDefault) == 0) {
			throw new AssetNotFoundException(assetId);
		}
	}

	@Override
	@Transactional
	public void grantDefaultAccess(UUID machineId) {
		repository.grantDefaultAccess(requireAgent(machineId));
	}

	private void requireAsset(UUID assetId) {
		if (assetId == null || !repository.existsAsset(assetId)) {
			throw new AssetNotFoundException(assetId);
		}
	}

	private static UUID requireAgent(UUID machineId) {
		if (machineId == null) {
			throw new IllegalArgumentException("machineId must not be null");
		}
		return machineId;
	}
}
