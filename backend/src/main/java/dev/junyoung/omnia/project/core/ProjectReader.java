package dev.junyoung.omnia.project.core;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectReader {

	Optional<ProjectView> get(UUID id);

	/** 만든 순서의 역순으로 돌려준다. status가 null이면 모든 상태를 돌려준다. */
	List<ProjectView> list(ProjectStatus status);
}
