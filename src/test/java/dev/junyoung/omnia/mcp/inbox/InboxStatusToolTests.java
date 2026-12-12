package dev.junyoung.omnia.mcp.inbox;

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

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("inbox_status 도구 호출")
class InboxStatusToolTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("제출한 항목의 상태를 id로 조회한다")
	void returnsStatusOfOwnSubmission() throws Exception {
		String token = token(Set.of(Permission.INGESTION_SUBMIT));
		String id = submit(token);

		callStatus(token, id)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.id").value(id))
			.andExpect(jsonPath("$.result.structuredContent.status").value("PENDING"))
			.andExpect(jsonPath("$.result.structuredContent.createdAt").isNotEmpty())
			.andExpect(jsonPath("$.result.structuredContent.processedAt").doesNotExist());
	}

	@Test
	@DisplayName("처리가 끝난 항목은 상태와 처리 시각을 돌려준다")
	void returnsProcessedStatus() throws Exception {
		String token = token(Set.of(Permission.INGESTION_SUBMIT));
		String id = submit(token);
		jdbc.sql("update ingestion.inbox set status = 'COMPLETED', processed_at = now() where id = :id")
			.param("id", UUID.fromString(id)).update();

		callStatus(token, id)
			.andExpect(jsonPath("$.result.structuredContent.status").value("COMPLETED"))
			.andExpect(jsonPath("$.result.structuredContent.processedAt").isNotEmpty());
	}

	@Test
	@DisplayName("다른 에이전트가 제출한 항목은 없는 것처럼 도구 오류가 된다")
	void hidesOtherAgentsSubmission() throws Exception {
		String id = submit(token(Set.of(Permission.INGESTION_SUBMIT)));

		callStatus(token(Set.of(Permission.INGESTION_SUBMIT)), id)
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("없는 id는 도구 오류이다")
	void unknownIdIsToolError() throws Exception {
		callStatus(token(Set.of(Permission.INGESTION_SUBMIT)), UUID.randomUUID().toString())
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("UUID 형식이 아닌 id는 도구 오류이다")
	void malformedIdIsToolError() throws Exception {
		callStatus(token(Set.of(Permission.INGESTION_SUBMIT)), "not-a-uuid")
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("ingestion:submit 권한이 없으면 도구 오류이다")
	void rejectsAgentWithoutSubmitPermission() throws Exception {
		String owner = token(Set.of(Permission.INGESTION_SUBMIT));
		String id = submit(owner);

		callStatus(token(Set.of(Permission.CURATION_PROCESS)), id)
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	private String submit(String token) throws Exception {
		String body = mvc.perform(post("/mcp")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
				.content("""
					{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"inbox_submit","arguments":{"content":"본문"}}}"""))
			.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.result.structuredContent.id");
	}

	private ResultActions callStatus(String token, String id) throws Exception {
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content("""
				{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"inbox_status","arguments":{"id":"%s"}}}"""
				.formatted(id)));
	}

	private String token(Set<Permission> permissions) {
		UUID agentId = administration.createAgent("status-" + UUID.randomUUID(), null, permissions);
		return administration.issueToken(agentId, null).token();
	}
}
