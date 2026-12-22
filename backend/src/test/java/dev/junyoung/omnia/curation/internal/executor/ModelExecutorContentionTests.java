package dev.junyoung.omnia.curation.internal.executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import dev.junyoung.omnia.curation.internal.CurationProperties;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.knowledge.read.KnowledgeReader;
import dev.junyoung.omnia.llm.models.LlmModels;
import dev.junyoung.omnia.memory.learning.LearningInput;
import dev.junyoung.omnia.project.document.ProjectDocumentReader;

@DisplayName("Inbox와 메모리 모델 호출 경합")
class ModelExecutorContentionTests {
	@Test
	@DisplayName("학습 중 같은 모델의 Inbox 호출은 시간 제한으로 실패한다")
	void inboxCannotOverlapLearning() throws Exception {
		UUID id = UUID.randomUUID();
		var entered = new CountDownLatch(1);
		var release = new CountDownLatch(1);
		var calls = new AtomicInteger();
		ChatModel model = new ChatModel() {
			@Override public ChatResponse call(Prompt prompt) {
				calls.incrementAndGet();
				entered.countDown();
				try { release.await(3, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
				return ChatResponse.builder().generations(List.of(new Generation(new AssistantMessage("{\"findings\":[]}")))).build();
			}
		};
		LlmModels models = mock(LlmModels.class);
		when(models.chatClient(id)).thenReturn(ChatClient.builder(model).build());
		when(models.modelIdentifier(id)).thenReturn("test");
		try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
			var lock = new ModelCallLock();
			var learning = new LearningExecutor(models, executor, lock);
			var inbox = new BuiltinExecutor(models, mock(KnowledgeReader.class), mock(ProjectDocumentReader.class),
				CurationProperties.defaults().toolLimits(), executor, lock);
			var first = executor.submit(() -> learning.open(id, Duration.ofSeconds(3)).decide(new LearningInput(List.of(), List.of())));
			assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
			var item = new ClaimedInbox(UUID.randomUUID(), "제목", "내용", Map.of(), 1);
			assertThatThrownBy(() -> inbox.open(id).route(new CurationExecutor.RoutingRequest(item, List.of(), Duration.ofMillis(100))))
				.isInstanceOf(IllegalStateException.class);
			assertThat(calls).hasValue(1);
			release.countDown();
			first.get(3, TimeUnit.SECONDS);
		}
	}
}
