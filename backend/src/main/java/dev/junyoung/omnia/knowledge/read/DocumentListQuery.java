package dev.junyoung.omnia.knowledge.read;

import java.util.List;

/**
 * q와 tag는 선택이며 함께 주면 둘 다 만족해야 한다. q는 공백으로 나눈 단어 모두와 일치해야 한다.
 * limit은 1~200(기본 50), offset은 0 이상.
 */
public record DocumentListQuery(String q, String tag, Integer limit, Integer offset) {

	public static final int DEFAULT_LIMIT = 50;
	public static final int MAX_LIMIT = 200;

	public DocumentListQuery {
		q = q == null || q.isBlank() ? null : q.strip();
		tag = tag == null || tag.isBlank() ? null : tag.strip().toLowerCase();
		limit = limit == null ? DEFAULT_LIMIT : limit;
		if (limit < 1 || limit > MAX_LIMIT) {
			throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
		}
		offset = offset == null ? 0 : offset;
		if (offset < 0) {
			throw new IllegalArgumentException("offset must not be negative");
		}
	}

	/** 소문자로 바꾼 검색 단어 목록. q가 없으면 비어 있다. */
	public List<String> terms() {
		return q == null ? List.of() : List.of(q.toLowerCase().split("\\s+"));
	}
}
