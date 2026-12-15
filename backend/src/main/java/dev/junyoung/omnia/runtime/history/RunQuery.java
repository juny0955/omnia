package dev.junyoung.omnia.runtime.history;

import java.util.Set;
import java.util.UUID;

/** 조건은 모두 선택이며 최신 실행부터 돌려준다. limit은 1~200(기본 50), offset은 0 이상. */
public record RunQuery(UUID agentId, UUID profileId, String status, Integer limit, Integer offset) {

	public static final int DEFAULT_LIMIT = 50;
	public static final int MAX_LIMIT = 200;
	private static final Set<String> STATUSES = Set.of("RUNNING", "SUCCEEDED", "FAILED", "SKIPPED", "ABORTED");

	public RunQuery {
		if (status != null) {
			status = status.strip().toUpperCase();
			if (!STATUSES.contains(status))
				throw new IllegalArgumentException("status must be one of " + STATUSES);
		}
		limit = limit == null ? DEFAULT_LIMIT : limit;
		if (limit < 1 || limit > MAX_LIMIT)
			throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
		offset = offset == null ? 0 : offset;
		if (offset < 0)
			throw new IllegalArgumentException("offset must not be negative");
	}
}
