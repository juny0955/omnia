package dev.junyoung.omnia.curation.internal.processing;

import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.junyoung.omnia.curation.InboxCuration;
import dev.junyoung.omnia.curation.internal.DecisionProperties;
import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.DecisionUnavailableException;
import dev.junyoung.omnia.decision.Decisions;
import dev.junyoung.omnia.decision.Subject;
import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.Proposal;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.ProposalRequest;
import dev.junyoung.omnia.curation.internal.model.ItemRecord;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Inbox 항목 하나를 가져와 실행 주체가 제안한 결정을 검증해 반영한다. 그 전에 보존 가치가 확실히 낮은 항목은
 * 실행 주체 없이 반려하며, 판단을 얻지 못하면 실행 주체가 처리한다. 어떤 예외든 항목을 fail로 끝내 PROCESSING에 남기지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ItemProcessor {

	private static final int ERROR_MESSAGE_MAX = 300;
	private static final int DECISION_INPUT_MAX = 10_000;

	private final InboxCuration curation;
	private final DecisionValidator validator;
	private final Decisions decisions;
	private final DecisionProperties decisionProperties;

	/** 처리 대기 항목이 없으면 실행 주체를 호출하지 않고 비어 있는 값을 돌려준다. */
	public Optional<ItemRecord> processNext(RunContext context) {
		return curation.claim().map(item -> process(item, context));
	}

	private ItemRecord process(ClaimedInbox item, RunContext context) {
		Instant startedAt = Instant.now();
		Integer inputTokens = null;
		Integer outputTokens = null;
		String model = null;
		try {
			Optional<String> rejection = screen(item, context);
			if (rejection.isPresent()) {
				curation.reject(item.id(), context.agentId(), rejection.get());
				return succeeded(item, InboxStatus.REJECTED, startedAt, null, null, null);
			}
			Proposal proposal = context.session()
				.propose(new ProposalRequest(item, context.systemPrompt(), context.itemTimeout()));
			inputTokens = proposal.inputTokens();
			outputTokens = proposal.outputTokens();
			model = proposal.model();
			ValidDecision decision = validator.validate(proposal.decision(), proposal.readDocumentIds(),
				proposal.truncatedDocumentIds());
			return switch (decision.action()) {
				case COMPLETE -> {
					curation.complete(item.id(), context.agentId(), decision.changes());
					yield succeeded(item, InboxStatus.COMPLETED, startedAt, inputTokens, outputTokens, proposal.model());
				}
				case REJECT -> {
					curation.reject(item.id(), context.agentId(), decision.reason());
					yield succeeded(item, InboxStatus.REJECTED, startedAt, inputTokens, outputTokens, proposal.model());
				}
			};
		} catch (Exception e) {
			return failed(item, context, e, startedAt, inputTokens, outputTokens, model);
		}
	}

	/** 보존 가치가 확실히 낮으면 반려 사유를 돌려준다. 판단을 끄거나 얻지 못하면 비어 있어 실행 주체가 처리한다. */
	private Optional<String> screen(ClaimedInbox item, RunContext context) {
		if (!decisionProperties.enabled())
			return Optional.empty();
		try {
			BooleanDecision decision = decisions.decide(InboxPolicies.RETENTION_VALUE, decisionInput(item),
				context.agentId(), new Subject("inbox", item.id()));
			if (decision.probability() > decisionProperties.rejectBelow())
				return Optional.empty();
			return Optional.of(String.format("판단 모듈: 보존 가치 낮음 (%.2f)", decision.probability()));
		} catch (DecisionUnavailableException e) {
			log.warn("보존 가치 판단을 얻지 못해 실행 주체가 처리한다: inbox={}", item.id(), e);
			return Optional.empty();
		}
	}

	private static String decisionInput(ClaimedInbox item) {
		String content = item.content().length() <= DECISION_INPUT_MAX ? item.content()
			: item.content().substring(0, DECISION_INPUT_MAX);
		return item.title() == null ? content : item.title() + "\n\n" + content;
	}

	private ItemRecord succeeded(ClaimedInbox item, InboxStatus status, Instant startedAt, Integer in, Integer out,
		String model) {
		return ItemRecord.succeeded(item.id(), status.name(), startedAt, in, out, model);
	}

	private ItemRecord failed(ClaimedInbox item, RunContext context, Exception cause, Instant startedAt,
		Integer in, Integer out, String model) {
		String message = describe(cause);
		log.warn("Inbox 항목 처리 실패: inbox={}, attempt={}", item.id(), item.attempt(), cause);
		String result = null;
		try {
			result = curation.fail(item.id(), context.agentId(), message).name();
		} catch (Exception failError) {
			log.error("Inbox 항목 fail 기록에 실패했다: inbox={}", item.id(), failError);
			message = message + " (fail 기록도 실패: " + describe(failError) + ")";
		}
		return ItemRecord.failed(item.id(), result, truncate(message), startedAt, in, out, model);
	}

	private static String describe(Throwable e) {
		String message = e.getMessage() == null ? "" : ": " + e.getMessage();
		return truncate(e.getClass().getSimpleName() + message);
	}

	private static String truncate(String text) {
		return text.length() <= ERROR_MESSAGE_MAX ? text : text.substring(0, ERROR_MESSAGE_MAX);
	}
}
