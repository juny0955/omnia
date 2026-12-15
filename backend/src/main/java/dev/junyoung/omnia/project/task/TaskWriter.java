package dev.junyoung.omnia.project.task;

import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.TaskNotFoundException;

public interface TaskWriter {

	/**
	 * 작업을 만든다. Activity도 같은 트랜잭션에서 남긴다.
	 *
	 * @throws ProjectNotFoundException 프로젝트가 없을 때
	 * @throws TaskNotFoundException 상위 작업이 없을 때
	 * @throws InvalidTaskException 상위 작업이 다른 프로젝트에 속할 때
	 */
	TaskWriteResult create(CreateTaskCommand command);

	/**
	 * 작업을 수정한다. 값이 실제로 바뀐 경우에만 version이 오르고, 바뀐 것이 없으면 changed가 false이다.
	 *
	 * @throws TaskNotFoundException 작업이나 상위 작업이 없을 때
	 * @throws TaskVersionConflictException expectedVersion이 현재 version과 다를 때
	 * @throws InvalidTaskException 허용되지 않는 상태 전이이거나, 상위 작업이 다른 프로젝트에 속하거나,
	 *         자기 자신이나 자손을 상위로 지정해 순환이 생길 때
	 */
	TaskWriteResult update(UpdateTaskCommand command);
}
