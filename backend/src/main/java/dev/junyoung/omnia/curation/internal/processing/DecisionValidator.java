package dev.junyoung.omnia.curation.internal.processing;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import dev.junyoung.omnia.curation.CreateChange;
import dev.junyoung.omnia.curation.CurationChange;
import dev.junyoung.omnia.curation.DocumentTarget;
import dev.junyoung.omnia.curation.LinkChange;
import dev.junyoung.omnia.curation.UpdateChange;
import dev.junyoung.omnia.curation.internal.executor.CurationDecision;

/**
 * LLM의 결정을 반영 가능한 변경으로 바꾸며 규칙을 검증한다. 문서 내용 자체의 검증은 knowledge가 한다.
 * 문서 변경 이력이 없으므로 수정은 이 항목을 처리하며 실제로 읽은 문서로 제한하고, 본문이 잘려 읽힌 문서는
 * 본문을 덮어쓸 수 없다.
 */
public class DecisionValidator {

	private final int maxChanges;

	public DecisionValidator(int maxChanges) {
		this.maxChanges = maxChanges;
	}

	public ValidDecision validate(CurationDecision decision, Set<UUID> readDocuments, Set<UUID> truncatedDocuments) {
		return validate(decision, readDocuments, truncatedDocuments, maxChanges);
	}

	public ValidDecision validate(CurationDecision decision, Set<UUID> readDocuments, Set<UUID> truncatedDocuments, int limit) {
		if (decision == null || decision.action() == null)
			throw new InvalidDecisionException("결정에 action(COMPLETE 또는 REJECT)이 필요하다");
		List<CurationDecision.Change> proposed = decision.changes() == null ? List.of() : decision.changes();
		return switch (decision.action()) {
			case REJECT -> reject(decision, proposed);
			case COMPLETE -> complete(proposed, readDocuments, truncatedDocuments, limit);
		};
	}

	private ValidDecision reject(CurationDecision decision, List<CurationDecision.Change> proposed) {
		if (decision.reason() == null || decision.reason().isBlank())
			throw new InvalidDecisionException("REJECT에는 reason이 필요하다");
		if (!proposed.isEmpty())
			throw new InvalidDecisionException("REJECT에는 변경을 넣을 수 없다");
		return ValidDecision.reject(decision.reason().strip());
	}

	private ValidDecision complete(List<CurationDecision.Change> proposed, Set<UUID> read, Set<UUID> truncated, int maxChanges) {
		if (proposed.size() > maxChanges)
			throw new InvalidDecisionException("변경은 최대 " + maxChanges + "개까지 허용된다: " + proposed.size());
		List<CurationChange> changes = proposed.stream().map(change -> toChange(change, read, truncated)).toList();
		return ValidDecision.complete(changes);
	}

	private CurationChange toChange(CurationDecision.Change change, Set<UUID> read, Set<UUID> truncated) {
		if (change == null || change.type() == null)
			throw new InvalidDecisionException("각 변경에는 type(CREATE, UPDATE, LINK)이 필요하다");
		try {
			return switch (change.type()) {
				case CREATE -> new CreateChange(change.ref(), change.title(), change.summary(), change.body(),
					change.tagIds(), change.newTagNames(), change.metadata());
				case UPDATE -> update(change, read, truncated);
				case LINK -> new LinkChange(new DocumentTarget(change.fromId(), change.fromRef()),
					new DocumentTarget(change.toId(), change.toRef()), change.relation());
			};
		} catch (IllegalArgumentException e) {
			throw new InvalidDecisionException("잘못된 " + change.type() + " 변경: " + e.getMessage(), e);
		}
	}

	private UpdateChange update(CurationDecision.Change change, Set<UUID> read, Set<UUID> truncated) {
		UpdateChange update = new UpdateChange(change.id(), change.title(), change.summary(), change.body(),
			change.tagIds(), change.newTagNames(), change.metadata());
		if (!read.contains(update.id()))
			throw new InvalidDecisionException("읽지 않은 문서는 수정할 수 없다: " + update.id());
		if (update.body() != null && truncated.contains(update.id()))
			throw new InvalidDecisionException("본문이 잘려 읽힌 문서의 본문은 바꿀 수 없다: " + update.id());
		return update;
	}
}
