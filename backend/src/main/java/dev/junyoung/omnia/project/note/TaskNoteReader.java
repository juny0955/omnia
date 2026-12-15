package dev.junyoung.omnia.project.note;

import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.project.TaskNotFoundException;

public interface TaskNoteReader {

	/**
	 * 작업의 기록을 최신순으로 돌려준다.
	 *
	 * @throws TaskNotFoundException 작업이 없을 때
	 */
	List<TaskNoteView> list(UUID taskId);
}
