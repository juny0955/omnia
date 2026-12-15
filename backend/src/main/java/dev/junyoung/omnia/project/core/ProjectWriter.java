package dev.junyoung.omnia.project.core;

import dev.junyoung.omnia.project.ProjectNotFoundException;

public interface ProjectWriter {

	/** 프로젝트를 만든다. Activity도 같은 트랜잭션에서 남긴다. */
	ProjectWriteResult create(CreateProjectCommand command);

	/**
	 * 프로젝트를 수정한다. 값이 실제로 바뀐 경우에만 갱신하고, 바뀐 것이 없으면 changed가 false이다.
	 *
	 * @throws ProjectNotFoundException 프로젝트가 없을 때
	 */
	ProjectWriteResult update(UpdateProjectCommand command);
}
