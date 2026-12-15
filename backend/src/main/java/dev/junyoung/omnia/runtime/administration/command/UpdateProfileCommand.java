package dev.junyoung.omnia.runtime.administration.command;

import java.util.UUID;

public record UpdateProfileCommand(UUID profileId, String name, String kind, UUID llmModelId, UUID promptAssetId,
	int maxItemsPerRun, int itemTimeoutSeconds, boolean enabled) {

	public UpdateProfileCommand {
		RuntimeRules.id(profileId, "profileId");
		name = RuntimeRules.name(name);
		kind = RuntimeRules.kind(kind);
		RuntimeRules.id(llmModelId, "llmModelId");
		RuntimeRules.id(promptAssetId, "promptAssetId");
		RuntimeRules.positive(maxItemsPerRun, "maxItemsPerRun");
		RuntimeRules.positive(itemTimeoutSeconds, "itemTimeoutSeconds");
	}
}
