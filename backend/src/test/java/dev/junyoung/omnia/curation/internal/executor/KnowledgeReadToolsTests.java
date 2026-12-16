package dev.junyoung.omnia.curation.internal.executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

import dev.junyoung.omnia.knowledge.LinkDirection;
import dev.junyoung.omnia.knowledge.LinkRelation;
import dev.junyoung.omnia.knowledge.read.DocumentDetail;
import dev.junyoung.omnia.knowledge.read.DocumentLinkView;
import dev.junyoung.omnia.knowledge.read.DocumentSummary;
import dev.junyoung.omnia.knowledge.read.KnowledgeReader;
import dev.junyoung.omnia.knowledge.read.KnowledgeSearchQuery;
import dev.junyoung.omnia.knowledge.read.TagCount;

@DisplayName("큐레이션 지식 읽기 도구")
class KnowledgeReadToolsTests {

	KnowledgeReader reader = mock(KnowledgeReader.class);
	KnowledgeReadTools tools;

	@BeforeEach
	void setUp() {
		tools = new KnowledgeReadTools(reader, new ToolLimits(3, 5, 10, 2, 2));
	}

	private DocumentDetail detail(UUID id, String body, int links) {
		List<DocumentLinkView> views = java.util.stream.IntStream.range(0, links)
			.mapToObj(i -> new DocumentLinkView(UUID.randomUUID(), "링크" + i, LinkRelation.RELATED, LinkDirection.MUTUAL))
			.toList();
		return new DocumentDetail(id, "제목", "요약", body, List.of("태그"), Map.of(), 3, OffsetDateTime.now(),
			OffsetDateTime.now(), views);
	}

	@Test
	@DisplayName("검색은 KnowledgeReader에 위임하고 결과 수를 상한으로 제한한다")
	void searchDelegatesWithCap() {
		var summary = new DocumentSummary(UUID.randomUUID(), "t", "s", List.of(), OffsetDateTime.now());
		when(reader.search(any())).thenReturn(List.of(summary));

		var result = tools.knowledgeSearch("배포", null, 50);

		assertThat(result.documents()).containsExactly(summary);
		var captor = ArgumentCaptor.forClass(KnowledgeSearchQuery.class);
		verify(reader).search(captor.capture());
		assertThat(captor.getValue().query()).isEqualTo("배포");
		assertThat(captor.getValue().limit()).isEqualTo(5);
	}

	@Test
	@DisplayName("검색어도 태그도 없으면 거부한다")
	void searchRequiresQueryOrTag() {
		assertThatThrownBy(() -> tools.knowledgeSearch(null, null, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("문서를 읽으면 본문·링크를 상한까지 돌려주고 읽은 문서로 기록한다")
	void getTruncatesAndRecordsRead() {
		UUID id = UUID.randomUUID();
		when(reader.get(id)).thenReturn(Optional.of(detail(id, "0123456789ABCDEF", 4)));

		var result = tools.knowledgeGet(id);

		assertThat(result.body()).isEqualTo("0123456789");
		assertThat(result.truncated()).isTrue();
		assertThat(result.bodyLength()).isEqualTo(16);
		assertThat(result.links()).hasSize(2);
		assertThat(result.totalLinks()).isEqualTo(4);
		assertThat(tools.readDocumentIds()).containsExactly(id);
		assertThat(tools.truncatedDocumentIds()).containsExactly(id);
	}

	@Test
	@DisplayName("짧은 본문은 그대로 돌려준다")
	void getKeepsShortBody() {
		UUID id = UUID.randomUUID();
		when(reader.get(id)).thenReturn(Optional.of(detail(id, "짧음", 0)));

		var result = tools.knowledgeGet(id);

		assertThat(result.body()).isEqualTo("짧음");
		assertThat(result.truncated()).isFalse();
		assertThat(tools.truncatedDocumentIds()).isEmpty();
	}

	@Test
	@DisplayName("없는 문서는 읽은 문서로 기록하지 않는다")
	void getMissingIsNotRecorded() {
		UUID id = UUID.randomUUID();
		when(reader.get(id)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> tools.knowledgeGet(id)).isInstanceOf(IllegalArgumentException.class);
		assertThat(tools.readDocumentIds()).isEmpty();
	}

	@Test
	@DisplayName("태그 목록도 상한까지만 돌려주고 전체 개수를 알려준다")
	void tagsCapped() {
		when(reader.listTags()).thenReturn(List.of(new TagCount(1, "a", 1), new TagCount(2, "b", 1),
			new TagCount(3, "c", 1)));

		var result = tools.knowledgeTags();

		assertThat(result.tags()).hasSize(2);
		assertThat(result.totalTags()).isEqualTo(3);
	}

	@Test
	@DisplayName("도구 호출 횟수가 상한을 넘으면 거부한다")
	void callLimit() {
		when(reader.listTags()).thenReturn(List.of());
		tools.knowledgeTags();
		tools.knowledgeTags();
		tools.knowledgeTags();

		assertThatThrownBy(tools::knowledgeTags).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("한도");
	}

	@Test
	@DisplayName("Spring AI 도구로 등록하면 세 도구가 이름대로 노출되고 JSON 입력으로 호출된다")
	void exposedAsSpringAiTools() {
		UUID id = UUID.randomUUID();
		when(reader.get(id)).thenReturn(Optional.of(detail(id, "본문", 0)));

		ToolCallback[] callbacks = ToolCallbacks.from(tools);

		assertThat(callbacks).extracting(c -> c.getToolDefinition().name())
			.containsExactlyInAnyOrder("knowledge_search", "knowledge_get", "knowledge_tags");
		ToolCallback get = java.util.Arrays.stream(callbacks)
			.filter(c -> c.getToolDefinition().name().equals("knowledge_get")).findFirst().orElseThrow();
		assertThat(get.call("{\"id\":\"" + id + "\"}")).contains("본문");
		assertThat(tools.readDocumentIds()).containsExactly(id);
	}
}
