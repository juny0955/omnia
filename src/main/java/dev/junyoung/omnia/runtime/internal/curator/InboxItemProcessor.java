package dev.junyoung.omnia.runtime.internal.curator;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.curation.InboxCuration;
import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.knowledge.read.KnowledgeReader;
import dev.junyoung.omnia.runtime.internal.model.ItemOutcome;
import dev.junyoung.omnia.runtime.internal.model.ItemRecord;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

/**
 * Inbox 항목 하나를 가져와 LLM으로 판단하고 검증한 결정을 반영한다. 어떤 예외든 항목을 fail로 끝내
 * PROCESSING에 남기지 않는다.
 */
@Slf4j
@Component
public class InboxItemProcessor {

	static final String SUBJECT_TYPE = "INBOX_ITEM";
	private static final int ERROR_MESSAGE_MAX = 300;

	private final InboxCuration curation;
	private final KnowledgeReader knowledge;
	private final ToolLimits toolLimits;
	private final DecisionValidator validator;
	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	@Autowired
	public InboxItemProcessor(InboxCuration curation, KnowledgeReader knowledge) {
		this(curation, knowledge, ToolLimits.defaults(), DecisionValidator.withDefaults());
	}

	InboxItemProcessor(InboxCuration curation, KnowledgeReader knowledge, ToolLimits toolLimits,
		DecisionValidator validator) {
		this.curation = curation;
		this.knowledge = knowledge;
		this.toolLimits = toolLimits;
		this.validator = validator;
	}

	/** 처리 대기 항목이 없으면 LLM을 호출하지 않고 비어 있는 값을 돌려준다. */
	public Optional<ItemRecord> processNext(CuratorContext context) {
		return curation.claim().map(item -> process(item, context));
	}

	private ItemRecord process(ClaimedInbox item, CuratorContext context) {
		Instant startedAt = Instant.now();
		KnowledgeReadTools tools = new KnowledgeReadTools(knowledge, toolLimits);
		Integer inputTokens = null;
		Integer outputTokens = null;
		try {
			ResponseEntity<ChatResponse, CurationDecision> response = ask(item, context, tools);
			Usage usage = response.response() == null ? null
				: response.response().getMetadata().getUsage();
			if (usage != null) {
				inputTokens = usage.getPromptTokens();
				outputTokens = usage.getCompletionTokens();
			}
			ValidDecision decision = validator.validate(response.entity(), tools.readDocumentIds(),
				tools.truncatedDocumentIds());
			return switch (decision.action()) {
				case COMPLETE -> {
					curation.complete(item.id(), context.agentId(), decision.changes());
					yield succeeded(item, InboxStatus.COMPLETED, startedAt, inputTokens, outputTokens);
				}
				case REJECT -> {
					curation.reject(item.id(), context.agentId(), decision.reason());
					yield succeeded(item, InboxStatus.REJECTED, startedAt, inputTokens, outputTokens);
				}
			};
		} catch (Exception e) {
			return failed(item, context, e, startedAt, inputTokens, outputTokens);
		}
	}

	private ResponseEntity<ChatResponse, CurationDecision> ask(ClaimedInbox item, CuratorContext context,
		KnowledgeReadTools tools) throws Exception {
		ChatClient client = context.chatClient();
		// 본문과 프롬프트의 중괄호가 템플릿 변수로 해석되지 않도록 매개변수로 넘긴다.
		Future<ResponseEntity<ChatResponse, CurationDecision>> call = executor.submit(() -> client.prompt()
			.system(s -> s.text("{systemPrompt}").param("systemPrompt", context.systemPrompt()))
			.user(u -> u.text("{item}").param("item", ItemPrompt.render(item, UUID.randomUUID())))
			.tools(tools)
			.call()
			.responseEntity(CurationDecision.class));
		try {
			return call.get(context.itemTimeout().toMillis(), TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			call.cancel(true);
			throw new IllegalStateException("항목 처리 제한 시간(" + context.itemTimeout().toSeconds() + "초)을 넘었다", e);
		} catch (ExecutionException e) {
			throw e.getCause() instanceof Exception cause ? cause : e;
		}
	}

	private ItemRecord succeeded(ClaimedInbox item, InboxStatus status, Instant startedAt, Integer in, Integer out) {
		return new ItemRecord(SUBJECT_TYPE, item.id(), ItemOutcome.SUCCEEDED, status.name(), null, startedAt,
			Instant.now(), in, out);
	}

	private ItemRecord failed(ClaimedInbox item, CuratorContext context, Exception cause, Instant startedAt,
		Integer in, Integer out) {
		String message = describe(cause);
		log.warn("Inbox 항목 처리 실패: inbox={}, attempt={}", item.id(), item.attempt(), cause);
		String result = null;
		try {
			result = curation.fail(item.id(), context.agentId(), message).name();
		} catch (Exception failError) {
			log.error("Inbox 항목 fail 기록에 실패했다: inbox={}", item.id(), failError);
			message = message + " (fail 기록도 실패: " + describe(failError) + ")";
		}
		return new ItemRecord(SUBJECT_TYPE, item.id(), ItemOutcome.FAILED, result, truncate(message), startedAt,
			Instant.now(), in, out);
	}

	private static String describe(Throwable e) {
		String message = e.getMessage() == null ? "" : ": " + e.getMessage();
		return truncate(e.getClass().getSimpleName() + message);
	}

	private static String truncate(String text) {
		return text.length() <= ERROR_MESSAGE_MAX ? text : text.substring(0, ERROR_MESSAGE_MAX);
	}

	@PreDestroy
	void shutdown() {
		executor.shutdownNow();
	}
}
