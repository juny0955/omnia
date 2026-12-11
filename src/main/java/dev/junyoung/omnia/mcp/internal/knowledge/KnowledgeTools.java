package dev.junyoung.omnia.mcp.internal.knowledge;

import java.util.UUID;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.knowledge.read.KnowledgeReader;
import dev.junyoung.omnia.knowledge.read.KnowledgeSearchQuery;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class KnowledgeTools {

	private final KnowledgeReader knowledgeReader;

	@McpTool(
		name = "knowledge_search",
		description = """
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
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAnyAuthority('knowledge:read', 'curation:process')")
	public KnowledgeSearchResult knowledgeSearch(
		@McpToolParam(
			description = "공백으로 구분한 검색 단어. 모든 단어가 포함된 문서만 나온다. tag를 주면 생략할 수 있다.",
			required = false
		) String query,
		@McpToolParam(
			description = "이 태그가 붙은 문서만 검색한다. knowledge_tags에서 확인한 이름을 쓴다.",
			required = false
		) String tag,
		@McpToolParam(
			description = "최대 결과 수. 기본 20, 최대 50.",
			required = false
		) Integer limit) {
		return new KnowledgeSearchResult(
			knowledgeReader.search(KnowledgeSearchQuery.of(query, tag, limit)));
	}

	@McpTool(
		name = "knowledge_get",
		description = """
			문서 하나를 본문과 함께 읽는다. knowledge_search가 돌려준 id를 쓴다.

			돌려주는 정보:
			- 본문(body)과 본문 길이(bodyLength), 요약, 태그, 메타데이터
			- version: 문서가 수정될 때마다 증가하는 번호
			- links: 이 문서와 연결된 문서의 id와 제목. 더 읽으려면 그 id로 다시 호출한다.

			링크 관계(relation)와 방향(direction):
			- RELATED: 서로 관련된 문서. 방향은 항상 MUTUAL이다.
			- PREREQUISITE: OUTGOING이면 이 문서를 읽기 전에 상대 문서가 먼저 필요하고,
			  INCOMING이면 상대 문서가 이 문서를 먼저 읽어야 한다.
			- PART_OF: OUTGOING이면 이 문서가 상대 문서의 일부이고, INCOMING이면 상대 문서가 이 문서의 일부다.
			- SUPERSEDES: OUTGOING이면 이 문서가 상대 문서를 대체하고, INCOMING이면 상대 문서가 이 문서를 대체한다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAnyAuthority('knowledge:read', 'curation:process')")
	public KnowledgeDocumentResult knowledgeGet(
		@McpToolParam(description = "knowledge_search 또는 링크가 돌려준 문서 id") UUID id) {
		return knowledgeReader.get(id)
			.map(KnowledgeDocumentResult::from)
			.orElseThrow(() -> new IllegalArgumentException("문서를 찾을 수 없다: " + id));
	}

	@McpTool(
		name = "knowledge_tags",
		description = """
			지식에 쓰인 태그의 id, 이름, 문서 수를 이름순으로 돌려준다.
			문서에 태그를 붙일 때는 여기서 확인한 id를 쓴다.
			무엇을 검색할지 모를 때 먼저 호출해 지식의 분류를 파악하고, knowledge_search의 tag로 문서를 둘러본다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAnyAuthority('knowledge:read', 'curation:process')")
	public KnowledgeTagsResult knowledgeTags() {
		return new KnowledgeTagsResult(knowledgeReader.listTags());
	}
}
