package dev.junyoung.omnia.registry;

import java.util.UUID;

public class AssetNotFoundException extends RuntimeException {

	public AssetNotFoundException(AssetType type, String name) {
		super("unknown asset: " + type + "/" + name);
	}

	public AssetNotFoundException(UUID assetId) {
		super("unknown asset: " + assetId);
	}
}
