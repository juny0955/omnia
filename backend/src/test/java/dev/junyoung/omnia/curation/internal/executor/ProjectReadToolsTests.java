package dev.junyoung.omnia.curation.internal.executor;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.project.document.*;

@DisplayName("프로젝트 문서 조회 도구")
class ProjectReadToolsTests {
	private final UUID project = UUID.randomUUID();
	private final UUID other = UUID.randomUUID();
	private final UUID id = UUID.randomUUID();
	private final ProjectDocumentReader reader = mock(ProjectDocumentReader.class);
	private final ProjectReadTools tools = new ProjectReadTools(reader, project, new ToolLimits(2, 1, 3, 1, 1));

	@Test
	@DisplayName("선택한 프로젝트만 목록에 포함하고 다른 프로젝트 본문은 차단한다")
	void restrictsProject() {
		var own = new ProjectDocumentSummary(id, project, "문서", DocumentType.NOTE, 2, null);
		var foreign = new ProjectDocumentSummary(other, other, "다른 문서", DocumentType.NOTE, 1, null);
		when(reader.list(project, null)).thenReturn(List.of(foreign, own));
		when(reader.get(other)).thenReturn(Optional.of(new ProjectDocumentView(
			other, other, "문서", "내용", DocumentType.NOTE, 1, null, null)));
		var list = tools.list(null);
		assertThat(list.documents()).containsExactly(own);
		assertThat(list.totalDocuments()).isEqualTo(1);
		assertThat(list.truncated()).isFalse();
		assertThatThrownBy(() -> tools.get(other)).isInstanceOf(IllegalArgumentException.class);
		assertThat(tools.readVersions()).isEmpty();
	}

	@Test
	@DisplayName("목록의 전체 개수와 잘림을 알린다")
	void reportsTruncatedList() {
		var first = new ProjectDocumentSummary(id, project, "첫째", DocumentType.NOTE, 1, null);
		var second = new ProjectDocumentSummary(other, project, "둘째", DocumentType.NOTE, 1, null);
		when(reader.list(project, null)).thenReturn(List.of(first, second));
		var result = tools.list(null);
		assertThat(result.documents()).containsExactly(first);
		assertThat(result.totalDocuments()).isEqualTo(2);
		assertThat(result.truncated()).isTrue();
	}

	@Test
	@DisplayName("본문을 제한하고 읽은 버전과 잘린 문서를 기록한다")
	void recordsRead() {
		when(reader.get(id)).thenReturn(Optional.of(new ProjectDocumentView(
			id, project, "문서", "12345", DocumentType.NOTE, 7, null, null)));
		var result = tools.get(id);
		assertThat(result.body()).isEqualTo("123");
		assertThat(result.bodyLength()).isEqualTo(5);
		assertThat(result.truncated()).isTrue();
		assertThat(tools.readVersions()).containsEntry(id, 7);
		assertThat(tools.truncatedDocumentIds()).containsExactly(id);
		tools.get(id);
		assertThatThrownBy(() -> tools.get(id)).isInstanceOf(IllegalStateException.class);
	}
}
