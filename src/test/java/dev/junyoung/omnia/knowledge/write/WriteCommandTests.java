package dev.junyoung.omnia.knowledge.write;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.knowledge.LinkRelation;

@DisplayName("지식 쓰기 커맨드")
class WriteCommandTests {

	private static final String LONG_BODY = "가".repeat(20_001);

	@Test
	@DisplayName("생성 커맨드는 제목을 다듬고 태그 id와 새 태그 이름의 중복을 제거한다")
	void createNormalizesTitleAndTags() {
		CreateDocumentCommand command = new CreateDocumentCommand(
			"  제목 ", "요약", "본문", List.of(3, 1, 3), List.of(" Java ", "java", "DB"), null);

		assertThat(command.title()).isEqualTo("제목");
		assertThat(command.tagIds()).containsExactly(3, 1);
		assertThat(command.newTagNames()).containsExactly("java", "db");
		assertThat(command.metadata()).isEmpty();
	}

	@Test
	@DisplayName("태그가 하나도 없으면 거부하고 둘 중 하나만 있어도 통과한다")
	void createRequiresAtLeastOneTag() {
		assertThatThrownBy(() -> new CreateDocumentCommand("제목", "요약", "본문", null, null, null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("tag");
		assertThatThrownBy(() -> new CreateDocumentCommand("제목", "요약", "본문", List.of(), List.of(), null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(new CreateDocumentCommand("제목", "요약", "본문", List.of(1), null, null).newTagNames()).isEmpty();
		assertThat(new CreateDocumentCommand("제목", "요약", "본문", null, List.of("java"), null).tagIds()).isEmpty();
	}

	@Test
	@DisplayName("제목·요약·본문이 비어 있으면 거부한다")
	void createRejectsBlankFields() {
		assertThatThrownBy(() -> new CreateDocumentCommand(" ", "요약", "본문", null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CreateDocumentCommand("제목", " ", "본문", null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CreateDocumentCommand("제목", "요약", " ", null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("요약이 500자를 넘으면 거부한다")
	void createRejectsLongSummary() {
		assertThat(new CreateDocumentCommand("제목", "가".repeat(500), "본문", List.of(1), null, null)).isNotNull();
		assertThatThrownBy(() -> new CreateDocumentCommand("제목", "가".repeat(501), "본문", null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("본문이 한도를 넘으면 현재 길이와 분할 안내를 담아 거부한다")
	void createRejectsLongBody() {
		assertThatThrownBy(() -> new CreateDocumentCommand("제목", "요약", LONG_BODY, null, null, null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("20001")
			.hasMessageContaining("split");
	}

	@Test
	@DisplayName("null 태그 id와 빈 새 태그 이름은 거부한다")
	void createRejectsInvalidTags() {
		assertThatThrownBy(() -> new CreateDocumentCommand("제목", "요약", "본문", Arrays.asList(1, null), null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new CreateDocumentCommand("제목", "요약", "본문", null, List.of(" "), null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("수정 커맨드는 바꿀 필드가 하나도 없으면 거부한다")
	void updateRejectsNoFields() {
		assertThatThrownBy(() -> new UpdateDocumentCommand(UUID.randomUUID(), null, null, null, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("새 태그 이름만 줘도 바꿀 필드로 인정한다")
	void updateAcceptsNewTagNamesOnly() {
		UpdateDocumentCommand command = new UpdateDocumentCommand(
			UUID.randomUUID(), null, null, null, null, List.of("Redis"), null);

		assertThat(command.tagIds()).isNull();
		assertThat(command.newTagNames()).containsExactly("redis");
	}

	@Test
	@DisplayName("본문을 바꿀 때 요약이 없으면 거부한다")
	void updateRequiresSummaryWithBody() {
		assertThatThrownBy(() -> new UpdateDocumentCommand(UUID.randomUUID(), null, null, "새 본문", null, null, null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("summary");
	}

	@Test
	@DisplayName("수정 커맨드의 null 필드는 그대로 null이다")
	void updateKeepsNulls() {
		UpdateDocumentCommand command = new UpdateDocumentCommand(
			UUID.randomUUID(), " 새 제목 ", null, null, List.of(1), null, Map.of());

		assertThat(command.title()).isEqualTo("새 제목");
		assertThat(command.summary()).isNull();
		assertThat(command.body()).isNull();
		assertThat(command.tagIds()).containsExactly(1);
		assertThat(command.newTagNames()).isNull();
		assertThat(command.metadata()).isEmpty();
	}

	@Test
	@DisplayName("태그를 바꾸는 수정은 합쳐서 하나 이상이어야 한다")
	void updateRequiresAtLeastOneTagWhenChangingTags() {
		assertThatThrownBy(() -> new UpdateDocumentCommand(UUID.randomUUID(), null, null, null, List.of(), null, null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("tag");
		assertThatThrownBy(() -> new UpdateDocumentCommand(UUID.randomUUID(), null, null, null, List.of(), List.of(), null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("수정 커맨드도 본문 한도를 검증한다")
	void updateRejectsLongBody() {
		assertThatThrownBy(() -> new UpdateDocumentCommand(UUID.randomUUID(), null, "요약", LONG_BODY, null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("링크 커맨드는 자기 링크와 null을 거부한다")
	void linkRejectsSelfAndNull() {
		UUID id = UUID.randomUUID();

		assertThatThrownBy(() -> new LinkCommand(id, id, LinkRelation.RELATED))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new LinkCommand(id, null, LinkRelation.RELATED))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new LinkCommand(id, UUID.randomUUID(), null))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
