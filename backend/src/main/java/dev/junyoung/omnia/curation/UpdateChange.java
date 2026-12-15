package dev.junyoung.omnia.curation;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 이미 있는 문서를 수정한다. null인 필드는 그대로 두며, 규칙은 knowledge의 수정과 같다. */
public record UpdateChange(
	UUID id,
	String title,
	String summary,
	String body,
	List<Integer> tagIds,
	List<String> newTagNames,
	Map<String, Object> metadata
) implements CurationChange {

	public UpdateChange {
		if (id == null) {
			throw new IllegalArgumentException("id must not be null");
		}
	}
}
