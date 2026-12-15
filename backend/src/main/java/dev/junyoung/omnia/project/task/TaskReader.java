package dev.junyoung.omnia.project.task;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskReader {

	Optional<TaskView> get(UUID id);

	/** 우선순위 높은 순, 같으면 만든 순서로 돌려준다. */
	List<TaskView> list(TaskListQuery query);

	/** 바로 아래 하위 작업을 만든 순서로 돌려준다. */
	List<TaskView> children(UUID parentId);
}
