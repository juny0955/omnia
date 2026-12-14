package dev.junyoung.omnia.ingestion.query;

import dev.junyoung.omnia.ingestion.InboxStatus;

/** status는 선택이다. limit은 1~200(기본 50), offset은 0 이상. */
public record InboxListQuery(InboxStatus status, Integer limit, Integer offset) {

	public static final int DEFAULT_LIMIT = 50;
	public static final int MAX_LIMIT = 200;

	public InboxListQuery {
		limit = limit == null ? DEFAULT_LIMIT : limit;
		if (limit < 1 || limit > MAX_LIMIT) {
			throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
		}
		offset = offset == null ? 0 : offset;
		if (offset < 0) {
			throw new IllegalArgumentException("offset must not be negative");
		}
	}
}
