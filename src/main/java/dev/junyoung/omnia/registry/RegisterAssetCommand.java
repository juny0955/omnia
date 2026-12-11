package dev.junyoung.omnia.registry;

/** 새 자산 등록 요청. 본문은 1번 버전이 된다. description은 없어도 된다. */
public record RegisterAssetCommand(AssetType type, String name, String description, String body) {

	public RegisterAssetCommand {
		type = AssetRules.type(type);
		name = AssetRules.name(name);
		description = AssetRules.description(description);
		body = AssetRules.body(body);
	}
}
