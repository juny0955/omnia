package dev.junyoung.omnia.knowledge.read;

import java.util.List;

/**
 * 검색 조건. query는 공백으로 나눈 단어 모두와 일치해야 한다(AND).
 * query 없이 tag만 주면 해당 태그의 문서를 최근 수정순으로 돌려준다.
 */
public record KnowledgeSearchQuery(String query, String tag, int limit) {

	public static final int DEFAULT_LIMIT = 20;
	public static final int MAX_LIMIT = 50;

	public KnowledgeSearchQuery {
		query = normalize(query);
		tag = normalize(tag);
		if (query == null && tag == null) {
			throw new IllegalArgumentException("query or tag must be provided");
		}
		if (tag != null) {
			tag = tag.toLowerCase();
		}
		limit = Math.clamp(limit, 1, MAX_LIMIT);
	}

	public static KnowledgeSearchQuery of(String query, String tag, Integer limit) {
		return new KnowledgeSearchQuery(query, tag, limit == null ? DEFAULT_LIMIT : limit);
	}

	/** 소문자로 바꾼 검색 단어 목록. query가 없으면 비어 있다. */
	public List<String> terms() {
		return query == null ? List.of() : List.of(query.toLowerCase().split("\\s+"));
	}

	private static String normalize(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}
}
