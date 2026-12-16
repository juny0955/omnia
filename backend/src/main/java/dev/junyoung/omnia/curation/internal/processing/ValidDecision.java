package dev.junyoung.omnia.curation.internal.processing;

import java.util.List;

import dev.junyoung.omnia.curation.CurationChange;
import dev.junyoung.omnia.curation.internal.executor.CurationDecision;

/** 검증을 통과한 결정. complete면 changes를 반영하고 reject면 reason으로 반려한다. */
public record ValidDecision(CurationDecision.Action action, String reason, List<CurationChange> changes) {

	public ValidDecision {
		changes = List.copyOf(changes);
	}

	public static ValidDecision complete(List<CurationChange> changes) {
		return new ValidDecision(CurationDecision.Action.COMPLETE, null, changes);
	}

	public static ValidDecision reject(String reason) {
		return new ValidDecision(CurationDecision.Action.REJECT, reason, List.of());
	}
}
