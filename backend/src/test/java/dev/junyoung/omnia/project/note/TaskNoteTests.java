package dev.junyoung.omnia.project.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.project.TaskNotFoundException;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("작업 기록")
class TaskNoteTests {

	@Autowired
	TaskNoteWriter writer;

	@Autowired
	TaskNoteReader reader;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("기록을 추가하면 저장되고 Activity가 남는다")
	void addsNoteWithActivity() {
		UUID projectId = project();
		UUID taskId = task(projectId);
		UUID agentId = UUID.randomUUID();

		UUID id = writer.add(new AddTaskNoteCommand(taskId, agentId, NoteType.HANDOFF, "남은 작업: 테스트"));

		TaskNoteView note = reader.list(taskId).getFirst();
		assertThat(note.id()).isEqualTo(id);
		assertThat(note.agentId()).isEqualTo(agentId);
		assertThat(note.type()).isEqualTo(NoteType.HANDOFF);
		assertThat(note.body()).isEqualTo("남은 작업: 테스트");
		assertThat(jdbc.sql("""
			SELECT count(*) FROM project.activity
			WHERE project_id = ? AND subject_type = 'TASK_NOTE' AND subject_id = ? AND agent_id = ?
			""").params(projectId, id, agentId).query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	@DisplayName("사용자가 쓴 기록은 에이전트가 비어 있다")
	void userNoteHasNoAgent() {
		UUID taskId = task(project());

		writer.add(new AddTaskNoteCommand(taskId, null, NoteType.COMMENT, "확인"));

		assertThat(reader.list(taskId).getFirst().agentId()).isNull();
	}

	@Test
	@DisplayName("기록은 최신순으로 조회된다")
	void listsNewestFirst() {
		UUID taskId = task(project());
		UUID first = writer.add(new AddTaskNoteCommand(taskId, null, NoteType.PROGRESS, "첫째"));
		UUID second = writer.add(new AddTaskNoteCommand(taskId, null, NoteType.PROGRESS, "둘째"));
		jdbc.sql("UPDATE project.task_note SET created_at = now() - interval '1 hour' WHERE id = ?")
			.params(first).update();

		List<TaskNoteView> notes = reader.list(taskId);

		assertThat(notes).extracting(TaskNoteView::id).containsExactly(second, first);
	}

	@Test
	@DisplayName("없는 작업에는 기록을 추가하거나 조회할 수 없다")
	void rejectsUnknownTask() {
		UUID unknown = UUID.randomUUID();

		assertThatThrownBy(() -> writer.add(new AddTaskNoteCommand(unknown, null, NoteType.COMMENT, "x")))
			.isInstanceOf(TaskNotFoundException.class);
		assertThatThrownBy(() -> reader.list(unknown)).isInstanceOf(TaskNotFoundException.class);
	}

	@Test
	@DisplayName("본문이 비어 있거나 유형이 없으면 명령을 만들 수 없다")
	void rejectsInvalidCommand() {
		UUID taskId = UUID.randomUUID();

		assertThatThrownBy(() -> new AddTaskNoteCommand(taskId, null, NoteType.COMMENT, " "))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AddTaskNoteCommand(taskId, null, null, "x"))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AddTaskNoteCommand(null, null, NoteType.COMMENT, "x"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private UUID project() {
		return jdbc.sql("INSERT INTO project.project (name) VALUES ('p') RETURNING id")
			.query(UUID.class).single();
	}

	private UUID task(UUID projectId) {
		return jdbc.sql("INSERT INTO project.task (project_id, title) VALUES (?, 't') RETURNING id")
			.params(projectId).query(UUID.class).single();
	}
}
