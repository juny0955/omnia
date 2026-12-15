package dev.junyoung.omnia.knowledge.read;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 문서 전문. version은 이후 수정 시 낙관적 락의 기준값으로 쓴다. */
public record DocumentDetail(
	UUID id,
	String title,
	String summary,
	String body,
	List<String> tags,
	Map<String, Object> metadata,
	int version,
	OffsetDateTime createdAt,
	OffsetDateTime updatedAt,
	List<DocumentLinkView> links
) {

	public DocumentDetail {
		tags = List.copyOf(tags);
		metadata = Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
		links = List.copyOf(links);
	}

	public int bodyLength() {
		return body.length();
	}
}
