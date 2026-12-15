package dev.junyoung.omnia.project.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.TaskNotFoundException;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("작업 쓰기")
class TaskWriterTests {

	@Autowired
	TaskWriter writer;

	@Autowired
	TaskReader reader;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("작업을 만들면 기본값으로 저장되고 Activity가 남는다")
	void createsTask() {
		UUID projectId = project();
		UUID agentId = UUID.randomUUID();

		TaskWriteResult result = writer.create(
			new CreateTaskCommand(projectId, null, " 스키마 설계 ", null, null, agentId));

		TaskView task = reader.get(result.id()).orElseThrow();
		assertThat(task.title()).isEqualTo("스키마 설계");
		assertThat(task.description()).isEmpty();
		assertThat(task.status()).isEqualTo(TaskStatus.TODO);
		assertThat(task.priority()).isEqualTo(TaskPriority.MEDIUM);
		assertThat(task.createdByAgentId()).isEqualTo(agentId);
		assertThat(task.version()).isEqualTo(1);
		assertThat(activityCount(result.id(), "CREATED")).isEqualTo(1);
	}

	@Test
	@DisplayName("없는 프로젝트나 없는 상위 작업에는 작업을 만들 수 없다")
	void rejectsUnknownProjectOrParent() {
		UUID projectId = project();

		assertThatThrownBy(() -> writer.create(create(UUID.randomUUID(), null, "a")))
			.isInstanceOf(ProjectNotFoundException.class);
		assertThatThrownBy(() -> writer.create(create(projectId, UUID.randomUUID(), "a")))
			.isInstanceOf(TaskNotFoundException.class);
	}

	@Test
	@DisplayName("상위 작업은 같은 프로젝트여야 한다")
	void parentMustBeInSameProject() {
		UUID other = task(project(), null);

		assertThatThrownBy(() -> writer.create(create(project(), other, "a")))
			.isInstanceOf(InvalidTaskException.class);
		UUID mine = task(project(), null);
		assertThatThrownBy(() -> writer.update(move(mine, 1, other)))
			.isInstanceOf(InvalidTaskException.class);
	}

	@Test
	@DisplayName("하위 작업을 만들고 상위 작업의 하위 목록으로 조회한다")
	void createsChildren() {
		UUID projectId = project();
		UUID parent = task(projectId, null);
		UUID first = task(projectId, parent);
		UUID second = task(projectId, parent);

		assertThat(reader.children(parent)).extracting(TaskView::id).containsExactlyInAnyOrder(first, second);
		assertThat(reader.list(new TaskListQuery(projectId, null, parent)))
			.extracting(TaskView::id).containsExactlyInAnyOrder(first, second);
	}

	@Test
	@DisplayName("자기 자신이나 자손을 상위로 지정하면 순환이라 거부한다")
	void rejectsCycles() {
		UUID projectId = project();
		UUID a = task(projectId, null);
		UUID b = task(projectId, a);
		UUID c = task(projectId, b);

		assertThatThrownBy(() -> writer.update(move(a, 1, a))).isInstanceOf(InvalidTaskException.class);
		assertThatThrownBy(() -> writer.update(move(a, 1, c))).isInstanceOf(InvalidTaskException.class);
		assertThat(reader.get(a).orElseThrow().parentId()).isNull();
	}

	@Test
	@DisplayName("상위 작업을 옮기고 최상위로 되돌릴 수 있다")
	void movesAndDetaches() {
		UUID projectId = project();
		UUID a = task(projectId, null);
		UUID b = task(projectId, null);

		writer.update(move(b, 1, a));
		assertThat(reader.get(b).orElseThrow().parentId()).isEqualTo(a);

		writer.update(new UpdateTaskCommand(b, 2, null, null, null, null, null, true, null));
		assertThat(reader.get(b).orElseThrow().parentId()).isNull();
	}

	@Test
	@DisplayName("값이 바뀌면 version이 오르고 상태 변경은 별도 Activity로 남는다")
	void updatesAndRecordsStatusChange() {
		UUID id = task(project(), null);

		TaskWriteResult result = writer.update(new UpdateTaskCommand(
			id, 1, "새 제목", null, TaskStatus.IN_PROGRESS, TaskPriority.HIGH, null, false, null));

		assertThat(result.changed()).isTrue();
		assertThat(result.version()).isEqualTo(2);
		TaskView task = reader.get(id).orElseThrow();
		assertThat(task.title()).isEqualTo("새 제목");
		assertThat(task.status()).isEqualTo(TaskStatus.IN_PROGRESS);
		assertThat(task.priority()).isEqualTo(TaskPriority.HIGH);
		assertThat(task.version()).isEqualTo(2);
		assertThat(activityCount(id, "STATUS_CHANGED")).isEqualTo(1);
		assertThat(activityCount(id, "UPDATED")).isEqualTo(1);
	}

	@Test
	@DisplayName("바뀐 것이 없으면 version과 Activity가 그대로다")
	void unchangedDoesNothing() {
		UUID id = task(project(), null);

		TaskWriteResult result = writer.update(new UpdateTaskCommand(
			id, 1, "작업", null, TaskStatus.TODO, null, null, false, null));

		assertThat(result.changed()).isFalse();
		assertThat(result.version()).isEqualTo(1);
		assertThat(reader.get(id).orElseThrow().version()).isEqualTo(1);
		assertThat(activityCount(id, "UPDATED")).isZero();
	}

	@Test
	@DisplayName("version이 맞지 않으면 충돌로 거부하고 수정하지 않는다")
	void rejectsStaleVersion() {
		UUID id = task(project(), null);
		writer.update(new UpdateTaskCommand(id, 1, "첫 수정", null, null, null, null, false, null));

		assertThatThrownBy(() -> writer.update(
			new UpdateTaskCommand(id, 1, "늦은 수정", null, null, null, null, false, null)))
			.isInstanceOf(TaskVersionConflictException.class);
		assertThat(reader.get(id).orElseThrow().title()).isEqualTo("첫 수정");
	}

	@Test
	@DisplayName("허용되지 않는 상태 전이는 거부한다")
	void rejectsInvalidTransition() {
		UUID id = task(project(), null);
		writer.update(new UpdateTaskCommand(id, 1, null, null, TaskStatus.CANCELLED, null, null, false, null));

		assertThatThrownBy(() -> writer.update(
			new UpdateTaskCommand(id, 2, null, null, TaskStatus.TODO, null, null, false, null)))
			.isInstanceOf(InvalidTaskException.class);
	}

	@Test
	@DisplayName("완료된 작업은 TODO로 재개할 수 있다")
	void reopensDoneTask() {
		UUID id = task(project(), null);
		writer.update(new UpdateTaskCommand(id, 1, null, null, TaskStatus.DONE, null, null, false, null));

		writer.update(new UpdateTaskCommand(id, 2, null, null, TaskStatus.TODO, null, null, false, null));

		assertThat(reader.get(id).orElseThrow().status()).isEqualTo(TaskStatus.TODO);
	}

	@Test
	@DisplayName("없는 작업은 수정할 수 없다")
	void rejectsUnknownTask() {
		assertThatThrownBy(() -> writer.update(
			new UpdateTaskCommand(UUID.randomUUID(), 1, "x", null, null, null, null, false, null)))
			.isInstanceOf(TaskNotFoundException.class);
	}

	@Test
	@DisplayName("목록은 상태로 거르고 우선순위 높은 순으로 정렬한다")
	void listsByStatusAndPriority() {
		UUID projectId = project();
		UUID low = writer.create(new CreateTaskCommand(projectId, null, "낮음", null, TaskPriority.LOW, null)).id();
		UUID urgent = writer.create(new CreateTaskCommand(projectId, null, "긴급", null, TaskPriority.URGENT, null)).id();
		UUID high = writer.create(new CreateTaskCommand(projectId, null, "높음", null, TaskPriority.HIGH, null)).id();
		writer.update(new UpdateTaskCommand(high, 1, null, null, TaskStatus.DONE, null, null, false, null));

		assertThat(reader.list(new TaskListQuery(projectId, null, null)))
			.extracting(TaskView::id).containsExactly(urgent, high, low);
		assertThat(reader.list(new TaskListQuery(projectId, TaskStatus.DONE, null)))
			.extracting(TaskView::id).containsExactly(high);
	}

	@Test
	@DisplayName("명령은 제목이 비었거나 바꿀 필드가 없으면 만들 수 없다")
	void rejectsInvalidCommands() {
		UUID id = UUID.randomUUID();

		assertThatThrownBy(() -> create(UUID.randomUUID(), null, " ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> create(UUID.randomUUID(), null, "a".repeat(201)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new UpdateTaskCommand(id, 1, null, null, null, null, null, false, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new UpdateTaskCommand(id, 1, null, null, null, null, id, true, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private CreateTaskCommand create(UUID projectId, UUID parentId, String title) {
		return new CreateTaskCommand(projectId, parentId, title, null, null, null);
	}

	private UpdateTaskCommand move(UUID id, int version, UUID parentId) {
		return new UpdateTaskCommand(id, version, null, null, null, null, parentId, false, null);
	}

	private UUID project() {
		return jdbc.sql("INSERT INTO project.project (name) VALUES ('p') RETURNING id")
			.query(UUID.class).single();
	}

	private UUID task(UUID projectId, UUID parentId) {
		return writer.create(create(projectId, parentId, "작업")).id();
	}

	private int activityCount(UUID taskId, String action) {
		return jdbc.sql("SELECT count(*) FROM project.activity WHERE subject_type = 'TASK' AND subject_id = ? AND action = ?")
			.params(taskId, action).query(Integer.class).single();
	}
}
