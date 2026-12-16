package dev.junyoung.omnia.registry;

public class DuplicateAssetException extends RuntimeException {

	public DuplicateAssetException(AssetType type, String name, AssetTarget target) {
		super("asset already exists: " + type + "/" + target + "/" + name);
	}
}
