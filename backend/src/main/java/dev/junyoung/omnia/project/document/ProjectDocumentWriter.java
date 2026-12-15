package dev.junyoung.omnia.project.document;

import dev.junyoung.omnia.project.ProjectDocumentNotFoundException;
import dev.junyoung.omnia.project.ProjectNotFoundException;

/** 외부 에이전트에는 열지 않는다. Inbox를 처리하는 Curator와 사용자 화면만 쓴다. */
public interface ProjectDocumentWriter {

	/**
	 * 문서를 만든다. Activity도 같은 트랜잭션에서 남긴다.
	 *
	 * @throws ProjectNotFoundException 프로젝트가 없을 때
	 */
	ProjectDocumentWriteResult create(CreateProjectDocumentCommand command);

	/**
	 * 문서를 수정한다. 값이 실제로 바뀐 경우에만 version이 오르고, 바뀐 것이 없으면 changed가 false이다.
	 *
	 * @throws ProjectDocumentNotFoundException 문서가 없을 때
	 * @throws ProjectDocumentVersionConflictException expectedVersion이 현재 version과 다를 때
	 */
	ProjectDocumentWriteResult update(UpdateProjectDocumentCommand command);
}
