package dev.junyoung.omnia.knowledge.read;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** 검색 결과 한 건. 본문을 열기 전에 읽을지 판단할 수 있는 정보만 담는다. */
public record DocumentSummary(
	UUID id,
	String title,
	String summary,
	List<String> tags,
	OffsetDateTime updatedAt
) {

	public DocumentSummary {
		tags = List.copyOf(tags);
	}
}
