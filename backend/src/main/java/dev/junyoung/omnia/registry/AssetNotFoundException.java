package dev.junyoung.omnia.registry;

import java.util.UUID;

public class AssetNotFoundException extends RuntimeException {

	public AssetNotFoundException(AssetType type, String name, AssetTarget target) {
		super("unknown asset: " + type + "/" + target + "/" + name);
	}

	public AssetNotFoundException(UUID assetId, int version) {
		super("unknown asset version: " + assetId + "/" + version);
	}

	public AssetNotFoundException(UUID assetId) {
		super("unknown asset: " + assetId);
	}
}
