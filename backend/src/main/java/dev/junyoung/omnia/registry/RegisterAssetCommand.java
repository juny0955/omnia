package dev.junyoung.omnia.registry;

import java.util.List;

public record RegisterAssetCommand(AssetType type, String name, AssetTarget target, String description, List<AssetFile> files) {

	public RegisterAssetCommand {
		type = AssetRules.type(type);
		name = AssetRules.name(name);
		if (target == null) {
			throw new IllegalArgumentException("target must be specified");
		}
		description = AssetRules.description(description);
		files = AssetRules.files(files);
		AssetRules.validateTypeFiles(type, target, files);
	}
}
