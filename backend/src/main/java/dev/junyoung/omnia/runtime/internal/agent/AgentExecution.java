package dev.junyoung.omnia.runtime.internal.agent;

import java.util.UUID;

import org.springframework.ai.chat.client.ChatClient;

import dev.junyoung.omnia.runtime.internal.model.ItemRecord;
import dev.junyoung.omnia.runtime.internal.model.ProfileConfig;
import dev.junyoung.omnia.runtime.internal.service.RunRecorder;

public record AgentExecution(UUID runId, ProfileConfig profile, ChatClient chatClient, RunRecorder recorder) {

	public void recordPromptVersion(int version) {
		recorder.recordPromptVersion(runId, version);
	}

	public void recordItem(ItemRecord item) {
		recorder.recordItem(runId, item);
	}
}
