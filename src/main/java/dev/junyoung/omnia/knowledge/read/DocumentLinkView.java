package dev.junyoung.omnia.knowledge.read;

import java.util.UUID;

import dev.junyoung.omnia.knowledge.LinkDirection;
import dev.junyoung.omnia.knowledge.LinkRelation;

/**
 * 조회한 문서에서 본 링크 한 건. 상대 문서의 id와 제목을 함께 담는다.
 * RELATED는 방향이 없어 항상 MUTUAL이고, 나머지는 이 문서 기준으로 나가는/들어오는 방향이다.
 */
public record DocumentLinkView(
	UUID documentId,
	String title,
	LinkRelation relation,
	LinkDirection direction
) {
}
