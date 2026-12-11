package dev.junyoung.omnia.registry;

import java.util.UUID;

/** 이미 있는 자산의 새 버전 게시 요청. */
public record PublishAssetCommand(UUID assetId, String body) {

	public PublishAssetCommand {
		if (assetId == null) {
			throw new IllegalArgumentException("assetId must not be null");
		}
		body = AssetRules.body(body);
	}
}
