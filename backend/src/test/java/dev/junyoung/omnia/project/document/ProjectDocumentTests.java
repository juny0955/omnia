package dev.junyoung.omnia.project.document;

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
import dev.junyoung.omnia.project.ProjectDocumentNotFoundException;
import dev.junyoung.omnia.project.ProjectNotFoundException;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("프로젝트 문서")
class ProjectDocumentTests {

	@Autowired
	ProjectDocumentWriter writer;

	@Autowired
	ProjectDocumentReader reader;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("문서를 만들면 version 1로 저장되고 Activity가 남는다")
	void createsDocument() {
		UUID projectId = project();
		UUID agentId = UUID.randomUUID();

		ProjectDocumentWriteResult result = writer.create(
			new CreateProjectDocumentCommand(projectId, " 아키텍처 ", "본문", DocumentType.DESIGN, agentId));

		ProjectDocumentView doc = reader.get(result.id()).orElseThrow();
		assertThat(doc.projectId()).isEqualTo(projectId);
		assertThat(doc.title()).isEqualTo("아키텍처");
		assertThat(doc.body()).isEqualTo("본문");
		assertThat(doc.type()).isEqualTo(DocumentType.DESIGN);
		assertThat(doc.version()).isEqualTo(1);
		assertThat(historyCount(result.id())).isZero();
		assertThat(jdbc.sql("""
			SELECT count(*) FROM project.activity
			WHERE project_id = ? AND subject_type = 'DOCUMENT' AND subject_id = ? AND action = 'CREATED' AND agent_id = ?
			""").params(projectId, result.id(), agentId).query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	@DisplayName("없는 프로젝트에는 문서를 만들 수 없다")
	void rejectsUnknownProject() {
		assertThatThrownBy(() -> writer.create(
			new CreateProjectDocumentCommand(UUID.randomUUID(), "t", "b", DocumentType.NOTE, null)))
			.isInstanceOf(ProjectNotFoundException.class);
	}

	@Test
	@DisplayName("문서를 수정하면 version이 오르고 Activity가 남는다")
	void updatesDocument() {
		UUID id = create(project(), "제목", DocumentType.NOTE);

		ProjectDocumentWriteResult result = writer.update(
			new UpdateProjectDocumentCommand(id, 1, null, "새 본문", DocumentType.DECISION, null));

		assertThat(result.changed()).isTrue();
		assertThat(result.version()).isEqualTo(2);
		ProjectDocumentView doc = reader.get(id).orElseThrow();
		assertThat(doc.title()).isEqualTo("제목");
		assertThat(doc.body()).isEqualTo("새 본문");
		assertThat(doc.type()).isEqualTo(DocumentType.DECISION);
		assertThat(doc.version()).isEqualTo(2);
		assertThat(jdbc.sql("SELECT version, title, body, type FROM project.document_history WHERE document_id = ?")
			.params(id).query().singleRow()).containsEntry("version", 1).containsEntry("title", "제목")
			.containsEntry("body", "본문").containsEntry("type", "NOTE");
		assertThat(jdbc.sql("SELECT count(*) FROM project.activity WHERE subject_id = ? AND action = 'UPDATED'")
			.params(id).query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	@DisplayName("바뀐 것이 없으면 version과 Activity가 그대로다")
	void unchangedDoesNothing() {
		UUID id = create(project(), "제목", DocumentType.NOTE);

		ProjectDocumentWriteResult result = writer.update(
			new UpdateProjectDocumentCommand(id, 1, "제목", "본문", DocumentType.NOTE, null));

		assertThat(result.changed()).isFalse();
		assertThat(result.version()).isEqualTo(1);
		assertThat(reader.get(id).orElseThrow().version()).isEqualTo(1);
		assertThat(historyCount(id)).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM project.activity WHERE subject_id = ? AND action = 'UPDATED'")
			.params(id).query(Integer.class).single()).isZero();
	}

	@Test
	@DisplayName("version이 맞지 않으면 충돌로 거부하고 수정하지 않는다")
	void rejectsStaleVersion() {
		UUID id = create(project(), "제목", DocumentType.NOTE);
		writer.update(new UpdateProjectDocumentCommand(id, 1, "첫 수정", null, null, null));

		assertThatThrownBy(() -> writer.update(
			new UpdateProjectDocumentCommand(id, 1, "늦은 수정", null, null, null)))
			.isInstanceOf(ProjectDocumentVersionConflictException.class);
		assertThat(reader.get(id).orElseThrow().title()).isEqualTo("첫 수정");
		assertThat(historyCount(id)).isEqualTo(1);
	}

	@Test
	@DisplayName("여러 번 수정하면 각 직전 버전이 남는다")
	void savesEachPreviousVersion() {
		UUID id = create(project(), "제목", DocumentType.NOTE);
		writer.update(new UpdateProjectDocumentCommand(id, 1, "두 번째", "새 본문", DocumentType.DESIGN, null));
		writer.update(new UpdateProjectDocumentCommand(id, 2, "세 번째", null, null, null));

		assertThat(jdbc.sql("SELECT version, title, body, type FROM project.document_history WHERE document_id = ? ORDER BY version")
			.params(id).query().listOfRows()).containsExactly(
				java.util.Map.of("version", 1, "title", "제목", "body", "본문", "type", "NOTE"),
				java.util.Map.of("version", 2, "title", "두 번째", "body", "새 본문", "type", "DESIGN"));
	}

	@Test
	@DisplayName("없는 문서는 수정할 수 없다")
	void rejectsUnknownDocument() {
		assertThatThrownBy(() -> writer.update(
			new UpdateProjectDocumentCommand(UUID.randomUUID(), 1, "x", null, null, null)))
			.isInstanceOf(ProjectDocumentNotFoundException.class);
	}

	@Test
	@DisplayName("목록은 본문 없이 프로젝트별로 조회하고 유형으로 거를 수 있다")
	void listsByProjectAndType() {
		UUID projectId = project();
		UUID design = create(projectId, "설계", DocumentType.DESIGN);
		UUID note = create(projectId, "메모", DocumentType.NOTE);
		create(project(), "다른 프로젝트", DocumentType.DESIGN);

		assertThat(reader.list(projectId, null)).extracting(ProjectDocumentSummary::id)
			.containsExactlyInAnyOrder(design, note);
		assertThat(reader.list(projectId, DocumentType.DESIGN)).extracting(ProjectDocumentSummary::id)
			.containsExactly(design);
	}

	@Test
	@DisplayName("명령은 제목이 비었거나 유형이 없거나 바꿀 필드가 없으면 만들 수 없다")
	void rejectsInvalidCommands() {
		UUID id = UUID.randomUUID();

		assertThatThrownBy(() -> new CreateProjectDocumentCommand(id, " ", "b", DocumentType.NOTE, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CreateProjectDocumentCommand(id, "t", "b", null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CreateProjectDocumentCommand(id, "a".repeat(201), "b", DocumentType.NOTE, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new UpdateProjectDocumentCommand(id, 1, null, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private UUID create(UUID projectId, String title, DocumentType type) {
		return writer.create(new CreateProjectDocumentCommand(projectId, title, "본문", type, null)).id();
	}

	private int historyCount(UUID id) {
		return jdbc.sql("SELECT count(*) FROM project.document_history WHERE document_id = ?")
			.params(id).query(Integer.class).single();
	}

	private UUID project() {
		return jdbc.sql("INSERT INTO project.project (name) VALUES ('p') RETURNING id")
			.query(UUID.class).single();
	}
}
