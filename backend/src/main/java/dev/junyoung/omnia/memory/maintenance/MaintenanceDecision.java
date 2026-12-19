package dev.junyoung.omnia.memory.maintenance;

import java.util.List;
import java.util.UUID;

/** LLM이 돌려주는 판단. action은 NONE(변경 없음), EDIT, SCOPE, MERGE, SPLIT, SUSPEND, ARCHIVE 중 하나다. */
public record MaintenanceDecision(String action, String reason, List<UUID> sourceIds, List<Output> outputs) {

	public record Output(String title, String content, String scope, String scopeKey) {
	}
}
