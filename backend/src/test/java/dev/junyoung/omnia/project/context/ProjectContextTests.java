package dev.junyoung.omnia.project.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentSummary;
import dev.junyoung.omnia.project.note.NoteType;
import dev.junyoung.omnia.project.task.TaskPriority;
import dev.junyoung.omnia.project.task.TaskStatus;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("프로젝트 컨텍스트")
class ProjectContextTests {

	private static final OffsetDateTime BASE = OffsetDateTime.parse("2026-01-01T00:00:00Z");

	@Autowired
	ProjectContextReader reader;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("없는 프로젝트는 조회할 수 없다")
	void rejectsUnknownProject() {
		assertThatThrownBy(() -> reader.get(UUID.randomUUID())).isInstanceOf(ProjectNotFoundException.class);
	}

	@Test
	@DisplayName("내용이 없는 프로젝트는 빈 목록을 돌려준다")
	void returnsEmptyLists() {
		UUID projectId = project("빈 프로젝트");

		ProjectContext context = reader.get(projectId);

		assertThat(context.project().id()).isEqualTo(projectId);
		assertThat(context.project().name()).isEqualTo("빈 프로젝트");
		assertThat(context.documents()).isEmpty();
		assertThat(context.activeTasks()).isEmpty();
		assertThat(context.recentNotes()).isEmpty();
		assertThat(context.recentActivities()).isEmpty();
	}

	@Test
	@DisplayName("문서는 본문 없이 요약만 나온다")
	void listsDocumentsWithoutBody() {
		UUID projectId = project("p");
		UUID documentId = document(projectId, "설계", "본문-비공개");

		ProjectContext context = reader.get(projectId);

		assertThat(context.documents()).singleElement().satisfies(document -> {
			assertThat(document.id()).isEqualTo(documentId);
			assertThat(document.title()).isEqualTo("설계");
			assertThat(document.type()).isEqualTo(DocumentType.DESIGN);
		});
		assertThat(context.toString()).doesNotContain("본문-비공개");
	}

	@Test
	@DisplayName("진행 중인 작업만 우선순위 높은 순으로 나온다")
	void listsActiveTasksByPriority() {
		UUID projectId = project("p");
		UUID low = task(projectId, null, "낮음", TaskStatus.TODO, TaskPriority.LOW);
		UUID urgent = task(projectId, low, "긴급", TaskStatus.BLOCKED, TaskPriority.URGENT);
		UUID medium = task(projectId, null, "보통", TaskStatus.TODO, TaskPriority.MEDIUM);
		UUID high = task(projectId, null, "높음", TaskStatus.IN_PROGRESS, TaskPriority.HIGH);
		task(projectId, null, "완료", TaskStatus.DONE, TaskPriority.URGENT);
		task(projectId, null, "취소", TaskStatus.CANCELLED, TaskPriority.URGENT);

		assertThat(reader.get(projectId).activeTasks()).containsExactly(
			new ActiveTask(urgent, low, "긴급", TaskStatus.BLOCKED, TaskPriority.URGENT),
			new ActiveTask(high, null, "높음", TaskStatus.IN_PROGRESS, TaskPriority.HIGH),
			new ActiveTask(medium, null, "보통", TaskStatus.TODO, TaskPriority.MEDIUM),
			new ActiveTask(low, null, "낮음", TaskStatus.TODO, TaskPriority.LOW));
	}

	@Test
	@DisplayName("HANDOFF와 BLOCKER 기록만 작업 제목, 본문과 함께 최신순으로 나온다")
	void listsHandoffAndBlockerNotes() {
		UUID projectId = project("p");
		UUID first = task(projectId, null, "첫 작업", TaskStatus.TODO, TaskPriority.MEDIUM);
		UUID done = task(projectId, null, "끝난 작업", TaskStatus.DONE, TaskPriority.MEDIUM);
		UUID handoff = note(done, NoteType.HANDOFF, "인수인계", BASE.plusMinutes(2));
		UUID blocker = note(first, NoteType.BLOCKER, "막힘", BASE.plusMinutes(1));
		note(first, NoteType.COMMENT, "의견", BASE.plusMinutes(3));
		note(first, NoteType.PROGRESS, "진행", BASE.plusMinutes(4));
		note(first, NoteType.RESULT, "결과", BASE.plusMinutes(5));

		List<RecentTaskNote> notes = reader.get(projectId).recentNotes();

		assertThat(notes).extracting(RecentTaskNote::id).containsExactly(handoff, blocker);
		assertThat(notes).extracting(RecentTaskNote::taskId).containsExactly(done, first);
		assertThat(notes).extracting(RecentTaskNote::taskTitle).containsExactly("끝난 작업", "첫 작업");
		assertThat(notes).extracting(RecentTaskNote::type).containsExactly(NoteType.HANDOFF, NoteType.BLOCKER);
		assertThat(notes).extracting(RecentTaskNote::body).containsExactly("인수인계", "막힘");
	}

	@Test
	@DisplayName("작업 기록은 프로젝트 전체에서 최근 10개까지만 나온다")
	void limitsNotes() {
		UUID projectId = project("p");
		List<UUID> tasks = List.of(
			task(projectId, null, "a", TaskStatus.TODO, TaskPriority.MEDIUM),
			task(projectId, null, "b", TaskStatus.TODO, TaskPriority.MEDIUM));
		List<UUID> ids = IntStream.range(0, 12)
			.mapToObj(i -> note(tasks.get(i % 2), NoteType.HANDOFF, "n" + i, BASE.plusMinutes(i)))
			.toList();

		assertThat(reader.get(projectId).recentNotes()).extracting(RecentTaskNote::id)
			.containsExactlyElementsOf(ids.reversed().subList(0, 10));
	}

	@Test
	@DisplayName("Activity는 최신순으로 20개까지만 나온다")
	void limitsActivities() {
		UUID projectId = project("p");
		List<UUID> ids = IntStream.range(0, 22)
			.mapToObj(i -> activity(projectId, UUID.randomUUID(), null, "{}", BASE.plusMinutes(i)))
			.toList();

		assertThat(reader.get(projectId).recentActivities()).extracting(RecentActivity::id)
			.containsExactlyElementsOf(ids.reversed().subList(0, 20));
	}

	@Test
	@DisplayName("Activity의 대상, 에이전트, payload가 그대로 나온다")
	void mapsActivity() {
		UUID projectId = project("p");
		UUID subjectId = UUID.randomUUID();
		UUID agentId = UUID.randomUUID();
		UUID id = activity(projectId, subjectId, agentId, "{\"title\": \"제목\", \"description\": true}", BASE);

		assertThat(reader.get(projectId).recentActivities()).singleElement().satisfies(activity -> {
			assertThat(activity.id()).isEqualTo(id);
			assertThat(activity.subjectType()).isEqualTo("TASK");
			assertThat(activity.subjectId()).isEqualTo(subjectId);
			assertThat(activity.action()).isEqualTo("UPDATED");
			assertThat(activity.agentId()).isEqualTo(agentId);
			assertThat(activity.payload()).containsEntry("title", "제목").containsEntry("description", true);
			assertThat(activity.createdAt().toInstant()).isEqualTo(BASE.toInstant());
		});
	}

	@Test
	@DisplayName("다른 프로젝트의 데이터는 섞이지 않는다")
	void isolatesProjects() {
		UUID mine = project("mine");
		UUID myDocument = document(mine, "내 문서", "");
		UUID myTask = task(mine, null, "내 작업", TaskStatus.TODO, TaskPriority.LOW);
		UUID myNote = note(myTask, NoteType.HANDOFF, "내 기록", BASE);
		UUID myActivity = activity(mine, myTask, null, "{}", BASE);
		UUID other = project("other");
		document(other, "남의 문서", "");
		UUID otherTask = task(other, null, "남의 작업", TaskStatus.TODO, TaskPriority.URGENT);
		note(otherTask, NoteType.HANDOFF, "남의 기록", BASE.plusMinutes(1));
		activity(other, otherTask, null, "{}", BASE.plusMinutes(1));

		ProjectContext context = reader.get(mine);

		assertThat(context.project().id()).isEqualTo(mine);
		assertThat(context.documents()).extracting(ProjectDocumentSummary::id).containsExactly(myDocument);
		assertThat(context.activeTasks()).extracting(ActiveTask::id).containsExactly(myTask);
		assertThat(context.recentNotes()).extracting(RecentTaskNote::id).containsExactly(myNote);
		assertThat(context.recentActivities()).extracting(RecentActivity::id).containsExactly(myActivity);
	}

	private UUID project(String name) {
		return jdbc.sql("INSERT INTO project.project (name) VALUES (?) RETURNING id")
			.params(name).query(UUID.class).single();
	}

	private UUID document(UUID projectId, String title, String body) {
		return jdbc.sql("""
			INSERT INTO project.document (project_id, title, body, type) VALUES (?, ?, ?, 'DESIGN') RETURNING id
			""").params(projectId, title, body).query(UUID.class).single();
	}

	private UUID task(UUID projectId, UUID parentId, String title, TaskStatus status, TaskPriority priority) {
		return jdbc.sql("""
			INSERT INTO project.task (project_id, parent_id, title, status, priority)
			VALUES (:projectId, :parentId::uuid, :title, :status, :priority) RETURNING id
			""")
			.param("projectId", projectId)
			.param("parentId", parentId)
			.param("title", title)
			.param("status", status.name())
			.param("priority", priority.name())
			.query(UUID.class).single();
	}

	private UUID note(UUID taskId, NoteType type, String body, OffsetDateTime createdAt) {
		return jdbc.sql("""
			INSERT INTO project.task_note (task_id, type, body, created_at) VALUES (?, ?, ?, ?) RETURNING id
			""").params(taskId, type.name(), body, createdAt).query(UUID.class).single();
	}

	private UUID activity(UUID projectId, UUID subjectId, UUID agentId, String payload, OffsetDateTime createdAt) {
		return jdbc.sql("""
			INSERT INTO project.activity (project_id, subject_type, subject_id, action, agent_id, payload, created_at)
			VALUES (:projectId, 'TASK', :subjectId, 'UPDATED', :agentId::uuid, :payload::jsonb, :createdAt)
			RETURNING id
			""")
			.param("projectId", projectId)
			.param("subjectId", subjectId)
			.param("agentId", agentId)
			.param("payload", payload)
			.param("createdAt", createdAt)
			.query(UUID.class).single();
	}
}
