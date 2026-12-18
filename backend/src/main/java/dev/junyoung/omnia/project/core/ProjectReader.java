package dev.junyoung.omnia.project.core;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface ProjectReader {

	Optional<ProjectView> get(UUID id);

	/** 만든 순서의 역순으로 돌려준다. status가 null이면 모든 상태를 돌려준다. */
	List<ProjectView> list(ProjectStatus status);

	/** 작업이 있는 프로젝트의 상태별 작업 수. 작업이 없는 프로젝트는 들어 있지 않다. */
	Map<UUID, TaskCounts> taskCounts();
}
