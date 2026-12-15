package dev.junyoung.omnia.runtime.administration.command;

import java.util.UUID;

public record RegisterProfileCommand(UUID agentId, String name, String kind, UUID llmModelId, UUID promptAssetId,
	int maxItemsPerRun, int itemTimeoutSeconds, boolean enabled) {

	public RegisterProfileCommand {
		RuntimeRules.id(agentId, "agentId");
		name = RuntimeRules.name(name);
		kind = RuntimeRules.kind(kind);
		RuntimeRules.id(llmModelId, "llmModelId");
		RuntimeRules.id(promptAssetId, "promptAssetId");
		RuntimeRules.positive(maxItemsPerRun, "maxItemsPerRun");
		RuntimeRules.positive(itemTimeoutSeconds, "itemTimeoutSeconds");
	}
}
