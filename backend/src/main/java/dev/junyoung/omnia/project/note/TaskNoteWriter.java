package dev.junyoung.omnia.project.note;

import java.util.UUID;

import dev.junyoung.omnia.project.TaskNotFoundException;

public interface TaskNoteWriter {

	/**
	 * 작업에 기록을 추가하고 새 기록의 id를 돌려준다. Activity도 같은 트랜잭션에서 남긴다.
	 *
	 * @throws TaskNotFoundException 작업이 없을 때
	 */
	UUID add(AddTaskNoteCommand command);
}
