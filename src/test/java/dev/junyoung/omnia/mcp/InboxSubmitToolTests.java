package dev.junyoung.omnia.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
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
import dev.junyoung.omnia.agent.AgentAdministration;
import dev.junyoung.omnia.agent.Permission;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("inbox_submit 도구 호출")
class InboxSubmitToolTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("제출하면 인증된 에이전트 이름으로 PENDING 저장되고 id를 돌려준다")
	void savesSubmissionAsAuthenticatedAgent() throws Exception {
		Agent agent = agent(Set.of(Permission.INGESTION_SUBMIT));

		String body = call(agent.token, """
			{"content":"본문","title":"제목","contentType":"MARKDOWN","metadata":{"source":"web"}}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.id").isNotEmpty())
			.andReturn().getResponse().getContentAsString();

		UUID id = UUID.fromString(JsonPath.read(body, "$.result.structuredContent.id"));
		Map<String, Object> row = jdbc.sql("""
				select title, content, content_type, submitted_by, status, metadata ->> 'source' as source
				from ingestion.inbox where id = :id""")
			.param("id", id).query().singleRow();
		assertThat(row.get("title")).isEqualTo("제목");
		assertThat(row.get("content")).isEqualTo("본문");
		assertThat(row.get("content_type")).isEqualTo("MARKDOWN");
		assertThat(row.get("source")).isEqualTo("web");
		assertThat(row.get("status")).isEqualTo("PENDING");
		assertThat(row.get("submitted_by")).isEqualTo(agent.id);
	}

	@Test
	@DisplayName("content만 있어도 제출된다")
	void acceptsContentOnly() throws Exception {
		call(agent(Set.of(Permission.INGESTION_SUBMIT)).token, """
			{"content":"본문"}""")
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.id").isNotEmpty());
	}

	@Test
	@DisplayName("ingestion:submit 권한이 없으면 도구 오류이고 저장되지 않는다")
	void rejectsAgentWithoutSubmitPermission() throws Exception {
		call(agent(Set.of(Permission.INGESTION_PROCESS)).token, """
			{"content":"본문"}""")
			.andExpect(jsonPath("$.result.isError").value(true));

		assertThat(inboxCount()).isZero();
	}

	@Test
	@DisplayName("content가 비어 있으면 도구 오류이고 저장되지 않는다")
	void rejectsBlankContent() throws Exception {
		call(agent(Set.of(Permission.INGESTION_SUBMIT)).token, """
			{"content":"  "}""")
			.andExpect(jsonPath("$.result.isError").value(true));

		assertThat(inboxCount()).isZero();
	}

	@Test
	@DisplayName("content가 100,000자를 넘으면 도구 오류이고 저장되지 않는다")
	void rejectsTooLongContent() throws Exception {
		call(agent(Set.of(Permission.INGESTION_SUBMIT)).token,
			"{\"content\":\"" + "x".repeat(100_001) + "\"}")
			.andExpect(jsonPath("$.result.isError").value(true));

		assertThat(inboxCount()).isZero();
	}

	@Test
	@DisplayName("에이전트마다 자기 이름으로 저장된다")
	void recordsEachSubmitter() throws Exception {
		Agent first = agent(Set.of(Permission.INGESTION_SUBMIT));
		Agent second = agent(Set.of(Permission.INGESTION_SUBMIT));

		call(first.token, "{\"content\":\"a\"}");
		call(second.token, "{\"content\":\"b\"}");

		assertThat(submitterOf("a")).isEqualTo(first.id);
		assertThat(submitterOf("b")).isEqualTo(second.id);
	}

	private ResultActions call(String token, String arguments) throws Exception {
		String request = """
			{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"inbox_submit","arguments":%s}}"""
			.formatted(arguments);
		return mvc.perform(post("/mcp")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content(request));
	}

	private Agent agent(Set<Permission> permissions) {
		UUID id = administration.createAgent("submit-" + UUID.randomUUID(), null, permissions);
		return new Agent(id, administration.issueToken(id, null).token());
	}

	private long inboxCount() {
		return jdbc.sql("select count(*) from ingestion.inbox").query(Long.class).single();
	}

	private UUID submitterOf(String content) {
		return jdbc.sql("select submitted_by from ingestion.inbox where content = :c")
			.param("c", content).query(UUID.class).single();
	}

	private record Agent(UUID id, String token) {
	}
}
