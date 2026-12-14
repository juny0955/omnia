package dev.junyoung.omnia.mcp.knowledge;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("knowledge 읽기 도구 호출")
class KnowledgeToolTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("knowledge_search는 요약과 태그를 돌려주고 본문은 돌려주지 않는다")
	void searchReturnsSummariesWithoutBody() throws Exception {
		UUID id = document("Redis 캐시", "캐시 전략 요약", "본문 내용");
		tag(id, "cache");

		call(reader(), "knowledge_search", """
			{"query":"redis"}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.documents.length()").value(1))
			.andExpect(jsonPath("$.result.structuredContent.documents[0].id").value(id.toString()))
			.andExpect(jsonPath("$.result.structuredContent.documents[0].title").value("Redis 캐시"))
			.andExpect(jsonPath("$.result.structuredContent.documents[0].summary").value("캐시 전략 요약"))
			.andExpect(jsonPath("$.result.structuredContent.documents[0].tags[0]").value("cache"))
			.andExpect(jsonPath("$.result.structuredContent.documents[0].body").doesNotExist());
	}

	@Test
	@DisplayName("knowledge_search는 tag만으로도 조회하고 limit을 지킨다")
	void searchByTagWithLimit() throws Exception {
		for (int i = 0; i < 3; i++) {
			tag(document("문서" + i, "요약", "본문"), "java");
		}

		call(reader(), "knowledge_search", """
			{"tag":"java","limit":2}""")
			.andExpect(jsonPath("$.result.structuredContent.documents.length()").value(2));
	}

	@Test
	@DisplayName("검색어와 태그가 모두 없으면 도구 오류이다")
	void searchWithoutQueryAndTagIsToolError() throws Exception {
		call(reader(), "knowledge_search", "{}")
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("knowledge_get은 본문과 길이와 버전과 링크를 돌려준다")
	void getReturnsDocumentWithLinks() throws Exception {
		UUID part = document("부분", "요약", "본문 내용");
		UUID whole = document("전체", "요약", "c");
		jdbc.sql("INSERT INTO knowledge.document_link (from_id, to_id, relation) VALUES (?, ?, 'PART_OF')")
			.params(part, whole).update();

		call(reader(), "knowledge_get", """
			{"id":"%s"}""".formatted(part))
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.body").value("본문 내용"))
			.andExpect(jsonPath("$.result.structuredContent.bodyLength").value(5))
			.andExpect(jsonPath("$.result.structuredContent.version").value(1))
			.andExpect(jsonPath("$.result.structuredContent.links[0].documentId").value(whole.toString()))
			.andExpect(jsonPath("$.result.structuredContent.links[0].title").value("전체"))
			.andExpect(jsonPath("$.result.structuredContent.links[0].relation").value("PART_OF"))
			.andExpect(jsonPath("$.result.structuredContent.links[0].direction").value("OUTGOING"));
	}

	@Test
	@DisplayName("없는 문서 id는 도구 오류이다")
	void unknownDocumentIsToolError() throws Exception {
		call(reader(), "knowledge_get", """
			{"id":"%s"}""".formatted(UUID.randomUUID()))
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("UUID 형식이 아닌 id는 도구 오류이다")
	void malformedIdIsToolError() throws Exception {
		call(reader(), "knowledge_get", """
			{"id":"not-a-uuid"}""")
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("knowledge_tags는 태그와 문서 수를 이름순으로 돌려준다")
	void tagsReturnsCounts() throws Exception {
		UUID first = document("a", "b", "c");
		UUID second = document("d", "e", "f");
		tag(first, "java");
		tag(second, "java");
		tag(second, "db");

		call(reader(), "knowledge_tags", "{}")
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.tags[0].id").isNumber())
			.andExpect(jsonPath("$.result.structuredContent.tags[0].name").value("db"))
			.andExpect(jsonPath("$.result.structuredContent.tags[0].documentCount").value(1))
			.andExpect(jsonPath("$.result.structuredContent.tags[1].name").value("java"))
			.andExpect(jsonPath("$.result.structuredContent.tags[1].documentCount").value(2));
	}

	@Test
	@DisplayName("knowledge:read 권한이 없으면 세 도구 모두 도구 오류이다")
	void rejectsAgentWithoutReadPermission() throws Exception {
		String token = token(Set.of(Permission.INGESTION_SUBMIT));
		UUID id = document("제목", "요약", "본문");

		call(token, "knowledge_search", """
			{"query":"제목"}""").andExpect(jsonPath("$.result.isError").value(true));
		call(token, "knowledge_get", """
			{"id":"%s"}""".formatted(id)).andExpect(jsonPath("$.result.isError").value(true));
		call(token, "knowledge_tags", "{}").andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("curation:process 권한만으로는 세 도구를 쓸 수 없다")
	void rejectsCurationPermissionOnly() throws Exception {
		String token = token(Set.of(Permission.CURATION_PROCESS));
		UUID id = document("제목", "요약", "본문");

		call(token, "knowledge_search", """
			{"query":"제목"}""").andExpect(jsonPath("$.result.isError").value(true));
		call(token, "knowledge_get", """
			{"id":"%s"}""".formatted(id)).andExpect(jsonPath("$.result.isError").value(true));
		call(token, "knowledge_tags", "{}").andExpect(jsonPath("$.result.isError").value(true));
	}

	private String reader() {
		return token(Set.of(Permission.KNOWLEDGE_READ));
	}

	private ResultActions call(String token, String tool, String arguments) throws Exception {
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content("""
				{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"%s","arguments":%s}}"""
				.formatted(tool, arguments)));
	}

	private String token(Set<Permission> permissions) {
		UUID agentId = administration.createAgent("knowledge-" + UUID.randomUUID(), null, permissions);
		return administration.issueToken(agentId, null).token();
	}

	private UUID document(String title, String summary, String body) {
		return jdbc.sql("""
				INSERT INTO knowledge.document (title, summary, body) VALUES (?, ?, ?) RETURNING id
				""")
			.params(title, summary, body)
			.query(UUID.class).single();
	}

	private void tag(UUID documentId, String name) {
		jdbc.sql("INSERT INTO knowledge.tag (name) VALUES (?) ON CONFLICT (name) DO NOTHING")
			.param(name).update();
		jdbc.sql("""
				INSERT INTO knowledge.document_tag (document_id, tag_id)
				SELECT ?, id FROM knowledge.tag WHERE name = ?
				""")
			.params(documentId, name).update();
	}
}
