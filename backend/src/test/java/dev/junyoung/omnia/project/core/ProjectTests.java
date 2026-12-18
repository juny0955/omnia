package dev.junyoung.omnia.project.core;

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

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("프로젝트")
class ProjectTests {

	@Autowired
	ProjectWriter writer;

	@Autowired
	ProjectReader reader;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("프로젝트를 만들면 ACTIVE로 저장되고 Activity가 남는다")
	void createsProject() {
		UUID id = writer.create(new CreateProjectCommand(" Omnia ", "개인 AI 지식 플랫폼", "에이전트 협업", "https://github.com/x/omnia")).id();

		ProjectView project = reader.get(id).orElseThrow();
		assertThat(project.name()).isEqualTo("Omnia");
		assertThat(project.goal()).isEqualTo("에이전트 협업");
		assertThat(project.repositoryUrl()).isEqualTo("https://github.com/x/omnia");
		assertThat(project.status()).isEqualTo(ProjectStatus.ACTIVE);
		assertThat(activityCount(id, "CREATED")).isEqualTo(1);
	}

	@Test
	@DisplayName("설명, 목표, 저장소 주소는 비워 둘 수 있다")
	void optionalFieldsCanBeEmpty() {
		UUID id = writer.create(new CreateProjectCommand("p", null, null, " ")).id();

		ProjectView project = reader.get(id).orElseThrow();
		assertThat(project.description()).isEmpty();
		assertThat(project.goal()).isEmpty();
		assertThat(project.repositoryUrl()).isNull();
	}

	@Test
	@DisplayName("값이 바뀌면 수정되고 상태 변경은 별도 Activity로 남는다")
	void updatesProject() {
		UUID id = writer.create(new CreateProjectCommand("p", null, null, "https://a")).id();

		ProjectWriteResult result = writer.update(new UpdateProjectCommand(
			id, "새 이름", "설명", null, null, true, ProjectStatus.COMPLETED, null));

		assertThat(result.changed()).isTrue();
		ProjectView project = reader.get(id).orElseThrow();
		assertThat(project.name()).isEqualTo("새 이름");
		assertThat(project.description()).isEqualTo("설명");
		assertThat(project.repositoryUrl()).isNull();
		assertThat(project.status()).isEqualTo(ProjectStatus.COMPLETED);
		assertThat(project.updatedAt()).isAfterOrEqualTo(project.createdAt());
		assertThat(activityCount(id, "STATUS_CHANGED")).isEqualTo(1);
		assertThat(activityCount(id, "UPDATED")).isEqualTo(1);
	}

	@Test
	@DisplayName("바뀐 것이 없으면 변경 없음으로 처리하고 Activity를 남기지 않는다")
	void unchangedDoesNothing() {
		UUID id = writer.create(new CreateProjectCommand("p", "d", null, null)).id();

		ProjectWriteResult result = writer.update(
			new UpdateProjectCommand(id, "p", "d", null, null, false, ProjectStatus.ACTIVE, null));

		assertThat(result.changed()).isFalse();
		assertThat(activityCount(id, "UPDATED")).isZero();
		assertThat(activityCount(id, "STATUS_CHANGED")).isZero();
	}

	@Test
	@DisplayName("없는 프로젝트는 수정할 수 없다")
	void rejectsUnknownProject() {
		assertThatThrownBy(() -> writer.update(
			new UpdateProjectCommand(UUID.randomUUID(), "x", null, null, null, false, null, null)))
			.isInstanceOf(ProjectNotFoundException.class);
	}

	@Test
	@DisplayName("목록은 상태로 거를 수 있다")
	void listsByStatus() {
		UUID active = writer.create(new CreateProjectCommand("a", null, null, null)).id();
		UUID archived = writer.create(new CreateProjectCommand("b", null, null, null)).id();
		writer.update(new UpdateProjectCommand(archived, null, null, null, null, false, ProjectStatus.ARCHIVED, null));

		assertThat(reader.list(ProjectStatus.ACTIVE)).extracting(ProjectView::id).contains(active)
			.doesNotContain(archived);
		assertThat(reader.list(null)).extracting(ProjectView::id).contains(active, archived);
	}

	@Test
	@DisplayName("작업 수는 프로젝트별 상태별로 집계되고 작업 없는 프로젝트는 빠진다")
	void countsTasksByStatus() {
		UUID withTasks = writer.create(new CreateProjectCommand("a", null, null, null)).id();
		UUID empty = writer.create(new CreateProjectCommand("b", null, null, null)).id();
		task(withTasks, "TODO");
		task(withTasks, "TODO");
		task(withTasks, "IN_PROGRESS");
		task(withTasks, "DONE");
		task(withTasks, "CANCELLED");

		assertThat(reader.taskCounts().get(withTasks)).isEqualTo(new TaskCounts(2, 1, 0, 1, 1));
		assertThat(reader.taskCounts()).doesNotContainKey(empty);
	}

	@Test
	@DisplayName("명령은 이름이 비었거나 바꿀 필드가 없으면 만들 수 없다")
	void rejectsInvalidCommands() {
		UUID id = UUID.randomUUID();

		assertThatThrownBy(() -> new CreateProjectCommand(" ", null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CreateProjectCommand("a".repeat(101), null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new UpdateProjectCommand(id, null, null, null, null, false, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new UpdateProjectCommand(id, null, null, null, "https://a", true, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private void task(UUID projectId, String status) {
		jdbc.sql("INSERT INTO project.task (project_id, title, status) VALUES (?, 't', ?)")
			.params(projectId, status).update();
	}

	private int activityCount(UUID projectId, String action) {
		return jdbc.sql("SELECT count(*) FROM project.activity WHERE subject_type = 'PROJECT' AND subject_id = ? AND action = ?")
			.params(projectId, action).query(Integer.class).single();
	}
}
