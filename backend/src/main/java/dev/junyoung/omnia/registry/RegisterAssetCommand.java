package dev.junyoung.omnia.registry;

import java.util.List;

public record RegisterAssetCommand(AssetType type, String name, AssetTarget target, String description, List<AssetFile> files) {

	public RegisterAssetCommand {
		type = AssetRules.type(type);
		name = AssetRules.name(name);
		if (target == null || (target == AssetTarget.COMMON && (type == AssetType.HOOK || type == AssetType.PLUGIN))) {
			throw new IllegalArgumentException("target must be specified for hooks and plugins");
		}
		description = AssetRules.description(description);
		files = AssetRules.files(files);
		AssetRules.validateTypeFiles(type, target, files);
	}
}
