package dev.junyoung.omnia.project.context;

import java.util.UUID;

import dev.junyoung.omnia.project.ProjectNotFoundException;

public interface ProjectContextReader {

	/**
	 * 프로젝트의 배경과 현재 상태를 한 번에 돌려준다.
	 *
	 * @throws ProjectNotFoundException 프로젝트가 없을 때
	 */
	ProjectContext get(UUID projectId);
}
