package dev.junyoung.omnia.curation.internal.processing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import dev.junyoung.omnia.curation.CurationChange;
import dev.junyoung.omnia.curation.InboxCuration;
import dev.junyoung.omnia.curation.ProjectCreateChange;
import dev.junyoung.omnia.curation.ProjectUpdateChange;
import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.ProjectProposal;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.ProjectProposalRequest;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.Proposal;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.ProposalRequest;
import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.RoutingRequest;
import dev.junyoung.omnia.curation.internal.model.ItemRecord;
import dev.junyoung.omnia.decision.DecisionUnavailableException;
import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class ItemProcessor {

	private static final int ERROR_MESSAGE_MAX = 300;

	private final InboxCuration curation;
	private final DecisionValidator validator;
	private final ProjectDecisionValidator projectValidator;
	private final CurationRouter router;
	private final ExecutorService curationItemExecutor;
	private final TransactionTemplate transaction;

	/** 처리 대기 항목이 없으면 실행 주체를 호출하지 않고 비어 있는 값을 돌려준다. */
	public Optional<ItemRecord> processNext(RunContext context) {
		return curation.claim().map(item -> process(item, context));
	}

	private ItemRecord process(ClaimedInbox item, RunContext context) {
		Instant startedAt = Instant.now();
		var deadline = new ItemDeadline(context.itemTimeout());
		Tokens tokens = new Tokens();
		try {
			CurationRouter.Result routing;
			if (context.tuning().decisionEnabled()) {
				routing = route(item, context, startedAt, deadline);
			} else {
				var active = deadline.call(curationItemExecutor, router::activeProjects);
				var proposal = deadline.call(curationItemExecutor,
					() -> context.session().route(new RoutingRequest(item, active, deadline.remaining())));
				tokens.add(proposal.inputTokens(), proposal.outputTokens());
				routing = router.routeWithLlm(item, active, proposal.decision());
			}
			List<String> reasons = new ArrayList<>();
			List<CurationChange> changes = new ArrayList<>();
			boolean completed = false;
			boolean otherDomain = routing.targets().size() > 1;
			for (CurationRouter.Target target : routing.targets()) {
				ValidDecision decision = decide(item, context, target, otherDomain, deadline, tokens);
				switch (decision.action()) {
					case COMPLETE -> {
						completed = true;
						changes.addAll(decision.changes());
					}
					case REJECT -> reasons.add(decision.reason());
				}
			}
			String reason = routing.rejectionReason() != null ? routing.rejectionReason() : String.join(" / ", reasons);
			InboxStatus status = persist(item, context, changes, completed, reason, deadline);
			return succeeded(item, status, startedAt, tokens.input, tokens.output);
		} catch (RoutingUnavailableException e) {
			throw e;
		} catch (Exception e) {
			return failed(item, context, e, startedAt, tokens.input, tokens.output);
		}
	}

	private InboxStatus persist(ClaimedInbox item, RunContext context, List<CurationChange> changes,
		boolean completed, String reason, ItemDeadline deadline) {
		return transaction.execute(status -> {
			deadline.remaining();
			if (completed)
				curation.complete(item.id(), context.agentId(), changes);
			else
				curation.reject(item.id(), context.agentId(), reason);
			deadline.remaining();
			return completed ? InboxStatus.COMPLETED : InboxStatus.REJECTED;
		});
	}

	private CurationRouter.Result route(ClaimedInbox item, RunContext context, Instant startedAt,
		ItemDeadline deadline) throws Exception {
		try {
			return deadline.call(curationItemExecutor, () -> router.route(item, context.agentId(), context.tuning()));
		} catch (DecisionUnavailableException cause) {
			String message = truncate("Jev 판단 실패: " + describe(cause));
			String result = null;
			try {
				curation.release(item.id());
				result = InboxStatus.PENDING.name();
			} catch (Exception releaseError) {
				cause.addSuppressed(releaseError);
				log.error("Jev 판단 실패 후 Inbox 항목을 반환하지 못했다: inbox={}", item.id(), releaseError);
			}
			throw new RoutingUnavailableException(ItemRecord.failed(item.id(), result, message, startedAt, null, null), cause);
		}
	}

	private ValidDecision decide(ClaimedInbox item, RunContext context, CurationRouter.Target target,
		boolean otherDomain, ItemDeadline deadline, Tokens tokens) throws Exception {
		deadline.remaining();
		if (target.projectId() == null) {
			String prompt = context.prompt().apply(InstructionDomain.KNOWLEDGE, otherDomain);
			Proposal proposal = context.session().propose(new ProposalRequest(item, prompt, deadline.remaining()));
			tokens.add(proposal.inputTokens(), proposal.outputTokens());
			return validator.validate(proposal.decision(), proposal.readDocumentIds(), proposal.truncatedDocumentIds(), context.tuning().maxChanges());
		}
		String prompt = context.prompt().apply(InstructionDomain.PROJECT, otherDomain);
		ProjectProposal proposal = context.projectSession().propose(
			new ProjectProposalRequest(item, target.projectId(), prompt, deadline.remaining()));
		tokens.add(proposal.inputTokens(), proposal.outputTokens());
		var decision = projectValidator.validate(proposal, target.projectId(), context.agentId(), context.tuning().maxChanges());
		return switch (decision.action()) {
			case REJECT -> ValidDecision.reject(decision.reason());
			case COMPLETE -> ValidDecision.complete(decision.changes().stream().<CurationChange>map(change -> switch (change) {
				case ProjectDecisionValidator.Create create -> new ProjectCreateChange(create.command());
				case ProjectDecisionValidator.Update update -> new ProjectUpdateChange(update.command());
			}).toList());
		};
	}

	private static final class Tokens {

		private Integer input;
		private Integer output;

		void add(Integer input, Integer output) {
			this.input = sum(this.input, input);
			this.output = sum(this.output, output);
		}

		private static Integer sum(Integer total, Integer value) {
			if (value == null)
				return total;
			return total == null ? value : total + value;
		}
	}

	private ItemRecord succeeded(ClaimedInbox item, InboxStatus status, Instant startedAt, Integer in, Integer out) {
		return ItemRecord.succeeded(item.id(), status.name(), startedAt, in, out);
	}

	private ItemRecord failed(ClaimedInbox item, RunContext context, Exception cause, Instant startedAt,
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
		return ItemRecord.failed(item.id(), result, truncate(message), startedAt, in, out);
	}

	private static String describe(Throwable e) {
		String message = e.getMessage() == null ? "" : ": " + e.getMessage();
		return truncate(e.getClass().getSimpleName() + message);
	}

	private static String truncate(String text) {
		return text.length() <= ERROR_MESSAGE_MAX ? text : text.substring(0, ERROR_MESSAGE_MAX);
	}
}
