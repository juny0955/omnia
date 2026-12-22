package dev.junyoung.omnia.curation.internal.processing;

import dev.junyoung.omnia.decision.DecisionUnavailableException;
import static org.mockito.ArgumentMatchers.contains;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import dev.junyoung.omnia.curation.CreateChange;
import dev.junyoung.omnia.curation.CurationChange;
import dev.junyoung.omnia.curation.InboxCuration;
import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.Decisions;
import dev.junyoung.omnia.decision.Subject;
import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.knowledge.read.KnowledgeReader;
import dev.junyoung.omnia.curation.internal.CurationProperties;
import dev.junyoung.omnia.curation.internal.DecisionProperties;
import dev.junyoung.omnia.curation.internal.executor.BuiltinExecutor;
import dev.junyoung.omnia.curation.internal.model.ItemOutcome;
import dev.junyoung.omnia.curation.internal.model.ItemRecord;
import dev.junyoung.omnia.llm.models.LlmModels;
import dev.junyoung.omnia.project.core.ProjectReader;
import dev.junyoung.omnia.project.document.ProjectDocumentReader;

@DisplayName("Inbox 항목 처리기")
class ItemProcessorTests {

	static class FakeChatModel implements ChatModel {

		final List<Prompt> prompts = new ArrayList<>();
		volatile Function<Prompt, String> answer = prompt -> "{}";

		@Override
		public ChatResponse call(Prompt prompt) {
			prompts.add(prompt);
			String text = answer.apply(prompt);
			return ChatResponse.builder()
				.generations(List.of(new Generation(new AssistantMessage(text))))
				.metadata(ChatResponseMetadata.builder().usage(new DefaultUsage(120, 45)).build())
				.build();
		}
	}

	private static final String COMPLETE_JSON = """
		{"action":"COMPLETE","changes":[{"type":"CREATE","ref":"a","title":"제목","summary":"요약","body":"본문",
		 "newTagNames":["태그"]}]}
		""";

	InboxCuration curation = mock(InboxCuration.class);
	KnowledgeReader knowledge = mock(KnowledgeReader.class);
	Decisions decisions = mock(Decisions.class);
	FakeChatModel model = new FakeChatModel();
	UUID agentId = UUID.randomUUID();
	ClaimedInbox item = new ClaimedInbox(UUID.randomUUID(), "제목", "원문 내용", Map.of(), 1);
	CurationProperties props = CurationProperties.defaults();
	LlmModels llmModels = mock(LlmModels.class);
	UUID modelId = UUID.randomUUID();
	ExecutorService itemExecutor = Executors.newVirtualThreadPerTaskExecutor();
	ItemProcessor processor;

	@BeforeEach
	void setUp() {
		processor = processorWith(DecisionProperties.defaults());
		when(curation.claim()).thenReturn(Optional.of(item));
		when(llmModels.chatClient(modelId)).thenReturn(ChatClient.builder(model).build());
		when(llmModels.modelIdentifier(modelId)).thenReturn("test-model");
		doReturn(new BooleanDecision(0.9)).when(decisions).decide(any(), anyString(), any(), any());
	}

	@AfterEach
	void tearDown() {
		itemExecutor.shutdownNow();
	}

	private RunContext context(Duration timeout) {
		return context("당신은 큐레이터다.", timeout);
	}

	private DecisionProperties routingProperties = DecisionProperties.defaults();
	private boolean routingEnabled = true;

	private RunContext context(String systemPrompt, Duration timeout) {
		try {
			var builtin = new BuiltinExecutor(llmModels, knowledge, mock(ProjectDocumentReader.class),
				props.toolLimits(), itemExecutor, new dev.junyoung.omnia.curation.internal.executor.ModelCallLock());
			return new RunContext(agentId, builtin.open(modelId), builtin.openProject(modelId),
				(domain, otherDomain) -> systemPrompt, timeout, new dev.junyoung.omnia.curation.internal.service.TuningSnapshot(routingEnabled, routingProperties.rejectBelow(), routingProperties.domainThreshold(), routingProperties.projectThreshold(), props.maxConsecutiveFailures(), props.maxChanges()));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private ItemRecord run() {
		return processor.processNext(context(Duration.ofSeconds(5))).orElseThrow();
	}

	@Test
	@DisplayName("대기 항목이 없으면 LLM을 호출하지 않는다")
	void emptyQueueSkipsModel() {
		when(curation.claim()).thenReturn(Optional.empty());

		assertThat(processor.processNext(context(Duration.ofSeconds(5)))).isEmpty();
		assertThat(model.prompts).isEmpty();
	}

	@Test
	@DisplayName("COMPLETE 결정은 변경을 반영하고 토큰 사용량과 함께 성공으로 기록한다")
	void completes() {
		model.answer = prompt -> COMPLETE_JSON;

		ItemRecord record = run();

		var changes = org.mockito.ArgumentCaptor.<List<CurationChange>>captor();
		verify(curation).complete(eq(item.id()), eq(agentId), changes.capture());
		assertThat(changes.getValue()).singleElement().isInstanceOf(CreateChange.class);
		assertThat(record.outcome()).isEqualTo(ItemOutcome.SUCCEEDED);
		assertThat(record.result()).isEqualTo("COMPLETED");
		assertThat(record.inboxId()).isEqualTo(item.id());
		assertThat(context(Duration.ofSeconds(5)).session().model()).isEqualTo("test-model");
		assertThat(record.inputTokens()).isEqualTo(120);
		assertThat(record.outputTokens()).isEqualTo(45);
		verify(curation, never()).fail(any(), any(), anyString());
	}

	@Test
	@DisplayName("REJECT 결정은 사유와 함께 반려한다")
	void rejects() {
		model.answer = prompt -> "{\"action\":\"REJECT\",\"reason\":\"이미 있는 내용\"}";

		ItemRecord record = run();

		verify(curation).reject(item.id(), agentId, "이미 있는 내용");
		assertThat(record.outcome()).isEqualTo(ItemOutcome.SUCCEEDED);
		assertThat(record.result()).isEqualTo("REJECTED");
	}

	@Test
	@DisplayName("읽지 않은 문서를 수정하려 하면 반영하지 않고 fail로 끝낸다")
	void failsOnUnreadUpdate() {
		model.answer = prompt -> "{\"action\":\"COMPLETE\",\"changes\":[{\"type\":\"UPDATE\",\"id\":\""
			+ UUID.randomUUID() + "\",\"title\":\"x\"}]}";
		when(curation.fail(eq(item.id()), eq(agentId), anyString())).thenReturn(InboxStatus.PENDING);

		ItemRecord record = run();

		verify(curation, never()).complete(any(), any(), anyList());
		assertThat(record.outcome()).isEqualTo(ItemOutcome.FAILED);
		assertThat(record.result()).isEqualTo("PENDING");
		assertThat(record.errorMessage()).contains("읽지 않은");
	}

	@Test
	@DisplayName("해석할 수 없는 출력은 fail로 끝낸다")
	void failsOnUnparsableOutput() {
		model.answer = prompt -> "결정을 내릴 수 없습니다";
		when(curation.fail(eq(item.id()), eq(agentId), anyString())).thenReturn(InboxStatus.PENDING);

		ItemRecord record = run();

		assertThat(record.outcome()).isEqualTo(ItemOutcome.FAILED);
		verify(curation).fail(eq(item.id()), eq(agentId), anyString());
	}

	@Test
	@DisplayName("모델 호출이 예외를 던지면 fail로 끝낸다")
	void failsOnModelError() {
		model.answer = prompt -> {
			throw new IllegalStateException("모델 오류");
		};
		when(curation.fail(eq(item.id()), eq(agentId), anyString())).thenReturn(InboxStatus.FAILED);

		ItemRecord record = run();

		assertThat(record.outcome()).isEqualTo(ItemOutcome.FAILED);
		assertThat(record.result()).isEqualTo("FAILED");
		assertThat(record.errorMessage()).contains("모델 오류");
	}

	@Test
	@DisplayName("반영 중 예외가 나도 fail로 끝낸다")
	void failsWhenCompleteThrows() {
		model.answer = prompt -> COMPLETE_JSON;
		doThrow(new IllegalArgumentException("태그가 없다")).when(curation).complete(any(), any(), anyList());
		when(curation.fail(eq(item.id()), eq(agentId), anyString())).thenReturn(InboxStatus.PENDING);

		ItemRecord record = run();

		assertThat(record.outcome()).isEqualTo(ItemOutcome.FAILED);
		assertThat(record.errorMessage()).contains("태그가 없다");
	}

	@Test
	@DisplayName("제한 시간을 넘기면 fail로 끝낸다")
	void failsOnTimeout() {
		model.answer = prompt -> {
			try {
				Thread.sleep(5_000);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return COMPLETE_JSON;
		};
		when(curation.fail(eq(item.id()), eq(agentId), anyString())).thenReturn(InboxStatus.PENDING);

		ItemRecord record = processor.processNext(context(Duration.ofMillis(200))).orElseThrow();

		assertThat(record.outcome()).isEqualTo(ItemOutcome.FAILED);
		assertThat(record.errorMessage()).contains("제한 시간");
		verify(curation, never()).complete(any(), any(), anyList());
	}

	@Test
	@DisplayName("fail 기록 자체가 실패해도 예외 없이 실패 이력을 돌려준다")
	void survivesFailError() {
		model.answer = prompt -> "잘못된 출력";
		when(curation.fail(any(), any(), anyString())).thenThrow(new IllegalStateException("DB 오류"));

		ItemRecord record = run();

		assertThat(record.outcome()).isEqualTo(ItemOutcome.FAILED);
		assertThat(record.result()).isNull();
		assertThat(record.errorMessage()).contains("DB 오류");
	}

	@Test
	@DisplayName("본문과 프롬프트의 중괄호가 템플릿으로 해석되지 않고 그대로 전달된다")
	void bracesAreNotTemplated() {
		item = new ClaimedInbox(UUID.randomUUID(), "설정", "{\"key\": \"{value}\"} 그리고 {unknown}", Map.of(), 2);
		when(curation.claim()).thenReturn(Optional.of(item));
		model.answer = prompt -> COMPLETE_JSON;
		var context = context("예시: {\"action\": \"REJECT\"} {x}", Duration.ofSeconds(5));

		ItemRecord record = processor.processNext(context).orElseThrow();

		assertThat(record.outcome()).isEqualTo(ItemOutcome.SUCCEEDED);
		Prompt prompt = model.prompts.getFirst();
		String all = prompt.getInstructions().stream().map(Message::getText).reduce("", String::concat);
		assertThat(all).contains("{\"key\": \"{value}\"} 그리고 {unknown}").contains("예시: {\"action\": \"REJECT\"} {x}");
	}

	@Test
	@DisplayName("항목 데이터는 경계로 감싸 지시로 따르지 않도록 알린다")
	void itemDataIsFenced() {
		model.answer = prompt -> COMPLETE_JSON;

		run();

		String all = model.prompts.getFirst().getInstructions().stream().map(Message::getText).reduce("", String::concat);
		assertThat(all).contains("=====BEGIN ITEM-").contains("=====END ITEM-").contains("따르지 않는다")
			.contains("원문 내용");
	}

	private ItemProcessor processorWith(DecisionProperties decisionProperties) {
		routingProperties = decisionProperties;
		var manager = mock(PlatformTransactionManager.class);
		when(manager.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
		return new ItemProcessor(curation, props.decisionValidator(),
			new ProjectDecisionValidator(props.maxChanges(), props.tools().maxBodyChars()),
			new CurationRouter(decisions, mock(ProjectReader.class)), itemExecutor,
			new TransactionTemplate(manager));
	}

	private void score(double probability) {
		doReturn(new BooleanDecision(probability)).when(decisions).decide(any(), anyString(), any(), any());
	}

	@Test
	@DisplayName("보존 가치가 임계값 이하이면 LLM 없이 반려한다")
	void rejectsLowValueWithoutLlm() {
		score(0.08);

		ItemRecord record = run();

		verify(curation).reject(eq(item.id()), eq(agentId), eq("보존 가치 낮음"));
		verify(curation, never()).complete(any(), any(), anyList());
		assertThat(model.prompts).isEmpty();
		assertThat(record.outcome()).isEqualTo(ItemOutcome.SUCCEEDED);
		assertThat(record.result()).isEqualTo("REJECTED");
		assertThat(record.inputTokens()).isNull();
		assertThat(record.outputTokens()).isNull();
	}

	@Test
	@DisplayName("임계값과 같으면 반려하고 조금이라도 높으면 LLM이 처리한다")
	void thresholdBoundary() {
		score(0.30);
		run();
		verify(curation).reject(eq(item.id()), eq(agentId), anyString());
		assertThat(model.prompts).isEmpty();

		score(0.9);
		doReturn(new BooleanDecision(0.31)).when(decisions)
			.decide(eq(InboxPolicies.ROUTING_VALUE), anyString(), any(), any());
		model.answer = prompt -> COMPLETE_JSON;
		ItemRecord record = run();

		assertThat(model.prompts).hasSize(1);
		assertThat(record.result()).isEqualTo("COMPLETED");
	}

	@Test
	@DisplayName("보존 가치가 높으면 판단 때문에 막히지 않고 LLM이 처리한다")
	void highValueGoesToLlm() {
		score(0.95);
		model.answer = prompt -> COMPLETE_JSON;

		ItemRecord record = run();

		assertThat(record.result()).isEqualTo("COMPLETED");
		verify(curation, never()).reject(any(), any(), anyString());
	}

	@Test
	@DisplayName("Jev 실패 후 반환도 실패하면 원래 판단 오류를 보존한다")
	void releaseFailurePreservesCause() {
		var cause = new DecisionUnavailableException("Jev 호출에 실패했다", null);
		var releaseError = new IllegalStateException("반환 실패");
		doThrow(cause).when(decisions).decide(any(), anyString(), any(), any());
		doThrow(releaseError).when(curation).release(item.id());

		assertThatThrownBy(this::run).isInstanceOf(RoutingUnavailableException.class).hasCause(cause);
		assertThat(cause.getSuppressed()).containsExactly(releaseError);
		assertThat(model.prompts).isEmpty();
		verify(curation, never()).fail(any(), any(), anyString());
	}

	@Test
	@DisplayName("판단을 끄면 LLM이 라우팅하고 사용량을 합산한다")
	void disabledSkipsDecision() {
		routingEnabled = false;
		score(0.01);
		model.answer = prompt -> model.prompts.size() == 1 ? "{\"reject\":false,\"knowledge\":true}" : COMPLETE_JSON;

		ItemRecord record = run();

		assertThat(record.result()).isEqualTo("COMPLETED");
		assertThat(record.inputTokens()).isEqualTo(240);
		assertThat(record.outputTokens()).isEqualTo(90);
		verify(decisions, never()).decide(any(), anyString(), any(), any());
	}

	@Test
	@DisplayName("LLM 라우팅 실패는 항목 실패로 기록한다")
	void routingFailureFailsItem() {
		routingEnabled = false;
		model.answer = prompt -> { throw new IllegalStateException("라우팅 실패"); };
		when(curation.fail(any(), any(), anyString())).thenReturn(InboxStatus.PENDING);
		ItemRecord record = run();
		assertThat(record.outcome()).isEqualTo(ItemOutcome.FAILED);
		verify(curation).fail(eq(item.id()), eq(agentId), contains("라우팅 실패"));
		verify(curation, never()).release(any());
	}

	@Test
	@DisplayName("임계값은 설정으로 바꿀 수 있다")
	void customThreshold() {
		processor = processorWith(new DecisionProperties(0.5, null, null));
		score(0.45);

		run();

		verify(curation).reject(eq(item.id()), eq(agentId), eq("보존 가치 낮음"));
		assertThat(model.prompts).isEmpty();
	}

	@Test
	@DisplayName("판단에는 보존 가치 정책으로 제목과 본문과 에이전트와 inbox 항목을 넘긴다")
	void passesPolicyAndInput() {
		model.answer = prompt -> COMPLETE_JSON;

		run();

		var state = org.mockito.ArgumentCaptor.forClass(String.class);
		verify(decisions).decide(eq(InboxPolicies.ROUTING_VALUE), state.capture(), eq(agentId),
			eq(new Subject("inbox", item.id())));
		assertThat(state.getValue()).isEqualTo("제목\n\n원문 내용");
	}

	@Test
	@DisplayName("긴 본문은 앞부분만 판단에 넘긴다")
	void truncatesLongInput() {
		item = new ClaimedInbox(UUID.randomUUID(), null, "가".repeat(15_000), Map.of(), 1);
		when(curation.claim()).thenReturn(Optional.of(item));
		model.answer = prompt -> COMPLETE_JSON;

		run();

		var state = org.mockito.ArgumentCaptor.forClass(String.class);
		verify(decisions).decide(eq(InboxPolicies.ROUTING_VALUE), state.capture(), any(), any());
		assertThat(state.getValue()).hasSize(10_000);
	}

	@Test
	@DisplayName("반려를 기록하지 못하면 항목을 fail로 끝낸다")
	void failsWhenRejectFails() {
		score(0.05);
		doThrow(new IllegalStateException("저장 실패")).when(curation).reject(any(), any(), anyString());
		when(curation.fail(any(), any(), anyString())).thenReturn(InboxStatus.PENDING);

		ItemRecord record = run();

		assertThat(record.outcome()).isEqualTo(ItemOutcome.FAILED);
		verify(curation).fail(eq(item.id()), eq(agentId), contains("저장 실패"));
	}
}
