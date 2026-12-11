package dev.junyoung.omnia.curation;

import java.util.UUID;

/** 변경이 가리키는 문서. 이미 있는 문서는 id로, 같은 요청에서 만든 문서는 ref로 가리키며 둘 중 하나만 준다. */
public record DocumentTarget(UUID id, String ref) {

	public DocumentTarget {
		ref = Refs.normalize(ref);
		if ((id == null) == (ref == null)) {
			throw new IllegalArgumentException("exactly one of id and ref must be given");
		}
	}

	public static DocumentTarget ofId(UUID id) {
		return new DocumentTarget(id, null);
	}

	public static DocumentTarget ofRef(String ref) {
		return new DocumentTarget(null, ref);
	}
}
