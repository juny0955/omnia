package dev.junyoung.omnia.runtime.internal.curator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;

import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.registry.AssetContent;
import dev.junyoung.omnia.registry.AssetNotFoundException;
import dev.junyoung.omnia.registry.AssetReader;
import dev.junyoung.omnia.registry.AssetType;
import dev.junyoung.omnia.runtime.internal.agent.AgentExecution;
import dev.junyoung.omnia.runtime.internal.model.ItemOutcome;
import dev.junyoung.omnia.runtime.internal.model.ItemRecord;
import dev.junyoung.omnia.runtime.internal.model.ProfileConfig;
import dev.junyoung.omnia.runtime.internal.service.RunRecorder;

@DisplayName("큐레이터 에이전트")
class CuratorAgentTests {

	InboxItemProcessor processor = mock(InboxItemProcessor.class);
	AssetReader assets = mock(AssetReader.class);
	RunRecorder recorder = mock(RunRecorder.class);
	ChatClient chatClient = mock(ChatClient.class);
	CuratorAgent agent = new CuratorAgent(processor, assets, CuratorProperties.defaults());
	UUID agentId = UUID.randomUUID();
	UUID promptId = UUID.randomUUID();
	UUID runId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		when(assets.getById(agentId, promptId)).thenReturn(new AssetContent(AssetType.PROMPT, "curator", 4, "프롬프트 본문"));
	}

	private AgentExecution execution(int maxItems) {
		ProfileConfig profile = new ProfileConfig(UUID.randomUUID(), agentId, "기본", "CURATOR", UUID.randomUUID(),
			promptId, maxItems, 90, true);
		return new AgentExecution(runId, profile, chatClient, recorder);
	}

	private ItemRecord record(ItemOutcome outcome) {
		return new ItemRecord("INBOX_ITEM", UUID.randomUUID(), outcome, outcome == ItemOutcome.SUCCEEDED ? "COMPLETED"
			: "PENDING", null, Instant.now(), Instant.now(), 1, 1);
	}

	@Test
	@DisplayName("종류와 필요한 권한을 알려 준다")
	void identity() {
		assertThat(agent.kind()).isEqualTo("CURATOR");
		assertThat(agent.requiredPermission()).isEqualTo(Permission.CURATION_PROCESS);
	}

	@Test
	@DisplayName("프롬프트와 프로필 설정으로 컨텍스트를 만들어 항목을 처리하고 기록한다")
	void processesUntilQueueEmpty() {
		ItemRecord first = record(ItemOutcome.SUCCEEDED);
		ItemRecord second = record(ItemOutcome.SUCCEEDED);
		when(processor.processNext(any())).thenReturn(Optional.of(first), Optional.of(second), Optional.empty());

		agent.execute(execution(10));

		var context = ArgumentCaptor.forClass(CuratorContext.class);
		verify(processor, times(3)).processNext(context.capture());
		assertThat(context.getValue().agentId()).isEqualTo(agentId);
		assertThat(context.getValue().chatClient()).isSameAs(chatClient);
		assertThat(context.getValue().systemPrompt()).isEqualTo("프롬프트 본문");
		assertThat(context.getValue().itemTimeout()).isEqualTo(Duration.ofSeconds(90));
		verify(recorder).recordPromptVersion(runId, 4);
		verify(recorder).recordItem(runId, first);
		verify(recorder).recordItem(runId, second);
	}

	@Test
	@DisplayName("프로필의 최대 항목 수까지만 처리한다")
	void stopsAtMaxItems() {
		when(processor.processNext(any())).thenReturn(Optional.of(record(ItemOutcome.SUCCEEDED)));

		agent.execute(execution(2));

		verify(processor, times(2)).processNext(any());
	}

	@Test
	@DisplayName("항목 하나가 실패해도 계속 처리하고 성공하면 연속 실패 횟수를 센 것을 되돌린다")
	void continuesAfterIsolatedFailures() {
		when(processor.processNext(any())).thenReturn(Optional.of(record(ItemOutcome.FAILED)),
			Optional.of(record(ItemOutcome.FAILED)), Optional.of(record(ItemOutcome.SUCCEEDED)),
			Optional.of(record(ItemOutcome.FAILED)), Optional.of(record(ItemOutcome.FAILED)), Optional.empty());

		agent.execute(execution(10));

		verify(processor, times(6)).processNext(any());
	}

	@Test
	@DisplayName("연속으로 실패하면 Run을 실패로 끝낸다")
	void abortsOnConsecutiveFailures() {
		when(processor.processNext(any())).thenReturn(Optional.of(record(ItemOutcome.FAILED)));

		assertThatThrownBy(() -> agent.execute(execution(10))).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("연속 3건");

		verify(processor, times(3)).processNext(any());
		verify(recorder, times(3)).recordItem(any(), any());
	}

	@Test
	@DisplayName("프롬프트를 읽지 못하면 항목을 가져오지 않고 실패한다")
	void failsWithoutPrompt() {
		when(assets.getById(agentId, promptId)).thenThrow(new AssetNotFoundException(promptId));

		assertThatThrownBy(() -> agent.execute(execution(10))).isInstanceOf(AssetNotFoundException.class);

		verify(processor, never()).processNext(any());
	}

	@Test
	@DisplayName("연속 실패 한도는 설정으로 바꿀 수 있다")
	void consecutiveFailureLimitIsConfigurable() {
		CuratorAgent strict = new CuratorAgent(processor, assets, new CuratorProperties(2, null, null));
		when(processor.processNext(any())).thenReturn(Optional.of(record(ItemOutcome.FAILED)));

		assertThatThrownBy(() -> strict.execute(execution(10))).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("연속 2건");

		verify(processor, times(2)).processNext(any());
	}
}
