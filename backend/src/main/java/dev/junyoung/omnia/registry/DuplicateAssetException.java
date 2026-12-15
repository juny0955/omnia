package dev.junyoung.omnia.registry;

public class DuplicateAssetException extends RuntimeException {

	public DuplicateAssetException(AssetType type, String name) {
		super("asset already exists: " + type + "/" + name);
	}
}
