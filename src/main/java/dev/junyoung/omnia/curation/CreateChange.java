package dev.junyoung.omnia.curation;

import java.util.List;
import java.util.Map;

/**
 * 새 문서를 만든다. ref는 같은 요청의 뒤쪽 변경이 이 문서를 가리키는 임시 이름이며 요청 안에서 유일해야 한다.
 * 문서 내용의 검증은 knowledge가 한다.
 */
public record CreateChange(
	String ref,
	String title,
	String summary,
	String body,
	List<Integer> tagIds,
	List<String> newTagNames,
	Map<String, Object> metadata
) implements CurationChange {

	public CreateChange {
		ref = Refs.normalize(ref);
	}
}
