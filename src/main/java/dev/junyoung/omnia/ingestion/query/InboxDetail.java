package dev.junyoung.omnia.ingestion.query;

import java.util.List;
import java.util.Map;

/** history는 attempt 오름차순이다. */
public record InboxDetail(InboxSummary summary, String content, Map<String, Object> metadata,
	List<InboxHistory> history) {
}
