package dev.junyoung.omnia.curation.internal.executor;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import dev.junyoung.omnia.knowledge.read.DocumentDetail;
import dev.junyoung.omnia.knowledge.read.DocumentLinkView;
import dev.junyoung.omnia.knowledge.read.DocumentSummary;
import dev.junyoung.omnia.knowledge.read.KnowledgeReader;
import dev.junyoung.omnia.knowledge.read.KnowledgeSearchQuery;
import dev.junyoung.omnia.knowledge.read.TagCount;

/**
 * 큐레이터가 판단 중에 지식을 읽는 도구. 항목 하나마다 새로 만들어 호출 횟수와 읽은 문서를 그 항목 안에서만 센다.
 * 읽기 전용이며, 반영은 LLM의 결정을 Java가 검증한 뒤 한다.
 */
public class KnowledgeReadTools {

	private final KnowledgeReader reader;
	private final ToolLimits limits;
	private final AtomicInteger calls = new AtomicInteger();
	private final Set<UUID> readDocuments = ConcurrentHashMap.newKeySet();
	private final Set<UUID> truncatedDocuments = ConcurrentHashMap.newKeySet();

	public KnowledgeReadTools(KnowledgeReader reader, ToolLimits limits) {
		this.reader = reader;
		this.limits = limits;
	}

	/** knowledge_get으로 실제로 읽은 문서의 id. */
	public Set<UUID> readDocumentIds() {
		return Set.copyOf(readDocuments);
	}

	/** 본문이 잘려서 읽힌 문서의 id. */
	public Set<UUID> truncatedDocumentIds() {
		return Set.copyOf(truncatedDocuments);
	}

	public record SearchResult(List<DocumentSummary> documents) {
	}

	/** truncated가 true이면 body는 앞부분만이고 bodyLength가 전체 길이다. */
	public record DocumentResult(UUID id, String title, String summary, String body, int bodyLength,
		boolean truncated, List<String> tags, Map<String, Object> metadata, int version, OffsetDateTime createdAt,
		OffsetDateTime updatedAt, List<DocumentLinkView> links, int totalLinks) {

		/** 본문·링크를 상한까지만 담고, 잘렸으면 truncated와 전체 개수로 알린다. */
		static DocumentResult from(DocumentDetail detail, ToolLimits limits) {
			boolean truncated = detail.body().length() > limits.maxBodyChars();
			String body = truncated ? detail.body().substring(0, limits.maxBodyChars()) : detail.body();
			List<DocumentLinkView> links = detail.links().stream().limit(limits.maxLinks()).toList();
			return new DocumentResult(detail.id(), detail.title(), detail.summary(), body, detail.bodyLength(),
				truncated, detail.tags(), detail.metadata(), detail.version(), detail.createdAt(), detail.updatedAt(),
				links, detail.links().size());
		}
	}

	public record TagsResult(List<TagCount> tags, int totalTags) {
	}

	@Tool(name = "knowledge_search", description = """
		Omnia 지식에서 문서를 검색한다. 본문은 포함하지 않고 id, 제목, 요약, 태그, 수정 시각만 돌려준다.
		읽는 순서:
		- 먼저 이 도구로 후보를 훑고, 읽을 문서를 요약으로 고른 뒤 knowledge_get으로 본문을 읽는다.
		- 무엇을 검색할지 모르겠으면 knowledge_tags로 태그를 보고 tag로 둘러본다.
		검색 방식:
		- query를 공백으로 나눈 모든 단어가 제목, 요약, 본문 중 어딘가에 포함된 문서만 나온다.
		- 단어는 부분 일치이며 대소문자를 구분하지 않는다. 형태소 분석이 없으므로 어미가 바뀌는 말은
		  어간 위주의 짧은 단어로 검색한다(예: '배포했다' 대신 '배포').
		- 결과가 없으면 단어를 줄이거나 다른 표현으로 다시 검색한다.
		- 제목에 일치하면 요약, 본문보다 앞에 나온다. 점수가 같으면 최근 수정 문서가 먼저다.
		- query 없이 tag만 주면 해당 태그의 문서를 최근 수정순으로 돌려준다.
		""")
	public SearchResult knowledgeSearch(
		@ToolParam(description = "공백으로 구분한 검색 단어. 모든 단어가 포함된 문서만 나온다. tag를 주면 생략할 수 있다.",
			required = false) String query,
		@ToolParam(description = "이 태그가 붙은 문서만 검색한다. knowledge_tags에서 확인한 이름을 쓴다.",
			required = false) String tag,
		@ToolParam(description = "최대 결과 수. 기본 20, 최대 20.", required = false) Integer limit) {
		countCall();
		int size = Math.min(limit == null ? limits.maxSearchResults() : limit, limits.maxSearchResults());
		return new SearchResult(reader.search(KnowledgeSearchQuery.of(query, tag, size)));
	}

	@Tool(name = "knowledge_get", description = """
		문서 하나를 본문과 함께 읽는다. knowledge_search가 돌려준 id를 쓴다.
		기존 문서를 수정하려면 먼저 이 도구로 그 문서를 읽어야 한다. 읽지 않은 문서의 수정은 거부된다.
		돌려주는 정보:
		- 본문(body)과 본문 길이(bodyLength), 요약, 태그, 메타데이터. 본문이 너무 길면 앞부분만 주고 truncated가 true다.
		- version: 문서가 수정될 때마다 증가하는 번호
		- links: 이 문서와 연결된 문서의 id와 제목. 더 읽으려면 그 id로 다시 호출한다.
		링크 관계(relation)와 방향(direction):
		- RELATED: 서로 관련된 문서. 방향은 항상 MUTUAL이다.
		- PREREQUISITE: OUTGOING이면 이 문서를 읽기 전에 상대 문서가 먼저 필요하고,
		  INCOMING이면 상대 문서가 이 문서를 먼저 읽어야 한다.
		- PART_OF: OUTGOING이면 이 문서가 상대 문서의 일부이고, INCOMING이면 상대 문서가 이 문서의 일부다.
		- SUPERSEDES: OUTGOING이면 이 문서가 상대 문서를 대체하고, INCOMING이면 상대 문서가 이 문서를 대체한다.
		""")
	public DocumentResult knowledgeGet(
		@ToolParam(description = "knowledge_search 또는 링크가 돌려준 문서 id") UUID id) {
		countCall();
		DocumentDetail detail = reader.get(id)
			.orElseThrow(() -> new IllegalArgumentException("문서를 찾을 수 없다: " + id));
		readDocuments.add(detail.id());
		DocumentResult result = DocumentResult.from(detail, limits);
		if (result.truncated())
			truncatedDocuments.add(detail.id());
		return result;
	}

	@Tool(name = "knowledge_tags", description = """
		지식에 쓰인 태그의 id, 이름, 문서 수를 이름순으로 돌려준다.
		문서에 태그를 붙일 때는 여기서 확인한 id를 쓴다.
		무엇을 검색할지 모를 때 먼저 호출해 지식의 분류를 파악하고, knowledge_search의 tag로 문서를 둘러본다.
		""")
	public TagsResult knowledgeTags() {
		countCall();
		List<TagCount> all = reader.listTags();
		return new TagsResult(all.stream().limit(limits.maxTags()).toList(), all.size());
	}

	private void countCall() {
		if (calls.incrementAndGet() > limits.maxCalls())
			throw new IllegalStateException("도구 호출 한도(" + limits.maxCalls() + "회)를 넘었다. 지금까지 읽은 내용으로 결정하라.");
	}
}
