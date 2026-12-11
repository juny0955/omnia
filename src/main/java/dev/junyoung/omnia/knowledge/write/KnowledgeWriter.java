package dev.junyoung.omnia.knowledge.write;

import dev.junyoung.omnia.knowledge.DocumentNotFoundException;
import dev.junyoung.omnia.knowledge.TagNotFoundException;

public interface KnowledgeWriter {

	/**
	 * 새 문서를 만든다. 태그는 이미 있는 태그의 id로 지정한다.
	 *
	 * @throws TagNotFoundException 없는 태그 id가 있을 때
	 */
	DocumentWriteResult create(CreateDocumentCommand command);

	/**
	 * 문서를 수정한다. 값이 실제로 바뀐 경우에만 UPDATE이고 version이 오르며,
	 * 바뀐 것이 없으면 UNCHANGED이다.
	 *
	 * @throws DocumentNotFoundException 문서가 없을 때
	 * @throws TagNotFoundException 없는 태그 id가 있을 때
	 */
	DocumentWriteResult update(UpdateDocumentCommand command);

	/**
	 * 두 문서를 연결한다. 이미 있으면 UNCHANGED이다.
	 *
	 * @throws DocumentNotFoundException 두 문서 중 하나가 없을 때
	 */
	LinkWriteResult link(LinkCommand command);

	/** 연결을 끊는다. 없으면 UNCHANGED이다. */
	LinkWriteResult unlink(LinkCommand command);
}
