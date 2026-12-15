package dev.junyoung.omnia.runtime.internal.curator;

import java.time.Duration;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.registry.AssetContent;
import dev.junyoung.omnia.registry.AssetReader;
import dev.junyoung.omnia.runtime.internal.agent.AgentExecution;
import dev.junyoung.omnia.runtime.internal.agent.InternalAgent;
import dev.junyoung.omnia.runtime.internal.model.ItemOutcome;
import dev.junyoung.omnia.runtime.internal.model.ItemRecord;
import dev.junyoung.omnia.runtime.internal.model.ProfileConfig;
import lombok.RequiredArgsConstructor;

/**
 * Inbox를 큐레이션하는 내부 에이전트. 프롬프트를 읽어 대기 항목이 없거나 프로필의 최대 항목 수에 이를 때까지
 * 항목을 하나씩 처리한다. 항목 하나가 실패해도 계속하지만, 연속으로 실패하면 모델이나 프롬프트 같은 공통 문제로
 * 보고 Run을 실패로 끝낸다.
 */
@Component
@RequiredArgsConstructor
class CuratorAgent implements InternalAgent {

	static final String KIND = "CURATOR";

	private final InboxItemProcessor processor;
	private final AssetReader assets;
	private final CuratorProperties properties;

	@Override
	public String kind() {
		return KIND;
	}

	@Override
	public Permission requiredPermission() {
		return Permission.CURATION_PROCESS;
	}

	@Override
	public boolean execute(AgentExecution execution) {
		ProfileConfig profile = execution.profile();
		AssetContent prompt = assets.getById(profile.agentId(), profile.promptAssetId());
		execution.recordPromptVersion(prompt.version());
		CuratorContext context = new CuratorContext(profile.agentId(), execution.chatClient(), prompt.body(),
			Duration.ofSeconds(profile.itemTimeoutSeconds()));

		int consecutiveFailures = 0;
		for (int processed = 0; processed < profile.maxItemsPerRun(); processed++) {
			Optional<ItemRecord> record = processor.processNext(context);
			if (record.isEmpty())
				return processed > 0;
			execution.recordItem(record.get());
			consecutiveFailures = record.get().outcome() == ItemOutcome.FAILED ? consecutiveFailures + 1 : 0;
			if (consecutiveFailures >= properties.maxConsecutiveFailures())
				throw new IllegalStateException("항목 처리가 연속 " + consecutiveFailures + "건 실패해 중단했다");
		}
		return true;
	}
}
