package dev.junyoung.omnia.project.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.project.internal.model.ActivitySubject;
import dev.junyoung.omnia.project.internal.repository.ProjectDocumentRepository;
import dev.junyoung.omnia.project.internal.service.ActivityRecorder;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@DisplayName("프로젝트 문서 이력 트랜잭션")
class ProjectDocumentHistoryTransactionTests {

	@Autowired
	ProjectDocumentWriter writer;

	@Autowired
	ProjectDocumentReader reader;

	@Autowired
	JdbcClient jdbc;

	@MockitoSpyBean
	ProjectDocumentRepository repository;

	@MockitoSpyBean
	ActivityRecorder activities;

	@Test
	@DisplayName("Activity 기록에 실패하면 문서와 이력이 롤백된다")
	void rollsBackHistoryWhenActivityFails() {
		UUID id = create();
		doThrow(new IllegalStateException("기록 실패")).when(activities)
			.record(any(), eq(ActivitySubject.DOCUMENT), eq(id), eq("UPDATED"), isNull(), any());

		assertThatThrownBy(() -> writer.update(new UpdateProjectDocumentCommand(id, 1, "수정", null, null, null)))
			.isInstanceOf(IllegalStateException.class);
		assertThat(reader.get(id).orElseThrow().title()).isEqualTo("원본");
		assertThat(reader.get(id).orElseThrow().version()).isEqualTo(1);
		assertThat(historyCount(id)).isZero();
	}

	@Test
	@DisplayName("동시 수정에서 한쪽은 버전 충돌로 실패한다")
	void concurrentUpdateReportsVersionConflict() throws Exception {
		UUID id = create();
		CyclicBarrier barrier = new CyclicBarrier(2);
		doAnswer(invocation -> {
			barrier.await(10, TimeUnit.SECONDS);
			return invocation.callRealMethod();
		}).when(repository).update(eq(id), anyInt(), anyString(), isNull(), isNull());

		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> updateResult(id, "첫 수정"));
			var second = executor.submit(() -> updateResult(id, "두 번째 수정"));
			assertThat(java.util.List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
				.containsExactlyInAnyOrder("성공", ProjectDocumentVersionConflictException.class.getName());
		}
		assertThat(reader.get(id).orElseThrow().version()).isEqualTo(2);
		assertThat(historyCount(id)).isEqualTo(1);
		assertThat(jdbc.sql("SELECT title FROM project.document_history WHERE document_id = ? AND version = 1")
			.params(id).query(String.class).single()).isEqualTo("원본");
	}

	private String updateResult(UUID id, String title) {
		try {
			writer.update(new UpdateProjectDocumentCommand(id, 1, title, null, null, null));
			return "성공";
		} catch (Exception e) {
			return e.getClass().getName();
		}
	}

	private UUID create() {
		UUID projectId = jdbc.sql("INSERT INTO project.project (name) VALUES ('p') RETURNING id")
			.query(UUID.class).single();
		return writer.create(new CreateProjectDocumentCommand(projectId, "원본", "본문", DocumentType.NOTE, null)).id();
	}

	private int historyCount(UUID id) {
		return jdbc.sql("SELECT count(*) FROM project.document_history WHERE document_id = ?")
			.params(id).query(Integer.class).single();
	}
}
