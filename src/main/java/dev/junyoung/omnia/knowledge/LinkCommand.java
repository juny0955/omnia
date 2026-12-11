package dev.junyoung.omnia.knowledge;

import java.util.UUID;

/** 방향은 fromId → toId이다. RELATED는 방향이 없어 순서를 구현이 정한다. */
public record LinkCommand(UUID fromId, UUID toId, LinkRelation relation) {

	public LinkCommand {
		if (fromId == null || toId == null || relation == null) {
			throw new IllegalArgumentException("fromId, toId and relation must not be null");
		}
		if (fromId.equals(toId)) {
			throw new IllegalArgumentException("a document cannot link to itself");
		}
	}
}
