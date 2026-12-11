package dev.junyoung.omnia.curation;

import dev.junyoung.omnia.knowledge.LinkRelation;

/** 두 문서를 잇는다. 방향은 from → to이며 RELATED는 방향이 없다. 이미 있는 연결이면 변화가 없다. */
public record LinkChange(DocumentTarget from, DocumentTarget to, LinkRelation relation) implements CurationChange {

	public LinkChange {
		if (from == null || to == null || relation == null) {
			throw new IllegalArgumentException("from, to and relation must not be null");
		}
	}
}
