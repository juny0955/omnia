package dev.junyoung.omnia.registry;

import java.util.List;
import java.util.UUID;

public record PublishAssetCommand(UUID assetId, List<AssetFile> files) {

	public PublishAssetCommand {
		if (assetId == null) {
			throw new IllegalArgumentException("assetId must not be null");
		}
		files = AssetRules.files(files);
	}
}
