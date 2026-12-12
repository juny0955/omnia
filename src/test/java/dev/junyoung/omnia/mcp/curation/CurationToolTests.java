package dev.junyoung.omnia.mcp.curation;

import static org.assertj.core.api.Assertions.assertThat;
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
@DisplayName("큐레이션 도구 호출")
class CurationToolTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("inbox_claim은 대기 항목을 PROCESSING으로 가져온다")
	void claimReturnsPendingItem() throws Exception {
		String id = submit("제목", "본문");

		call(curator(), "inbox_claim", "{}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.claimed").value(true))
			.andExpect(jsonPath("$.result.structuredContent.item.id").value(id))
			.andExpect(jsonPath("$.result.structuredContent.item.title").value("제목"))
			.andExpect(jsonPath("$.result.structuredContent.item.content").value("본문"))
			.andExpect(jsonPath("$.result.structuredContent.item.attempt").value(1));
		assertThat(inboxStatus(id)).isEqualTo("PROCESSING");
	}

	@Test
	@DisplayName("제목 없이 제출한 항목은 title 없이 가져온다")
	void claimOmitsMissingTitle() throws Exception {
		String id = jdbc.sql("INSERT INTO ingestion.inbox (content, submitted_by) VALUES ('본문', gen_random_uuid()) "
			+ "RETURNING id").query(String.class).single();

		call(curator(), "inbox_claim", "{}")
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.item.id").value(id))
			.andExpect(jsonPath("$.result.structuredContent.item.title").doesNotExist());
	}

	@Test
	@DisplayName("대기 항목이 없으면 claimed가 false이다")
	void claimReturnsNotClaimedWhenEmpty() throws Exception {
		call(curator(), "inbox_claim", "{}")
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.claimed").value(false))
			.andExpect(jsonPath("$.result.structuredContent.item").doesNotExist());
	}

	@Test
	@DisplayName("inbox_complete는 문서를 만들고 연결해 항목을 COMPLETED로 확정한다")
	void completeCreatesAndLinks() throws Exception {
		String curator = curator();
		UUID existing = document("기존 문서");
		int tag = tag("curation-test");
		String inbox = submit("제목", "본문");
		call(curator, "inbox_claim", "{}");

		call(curator, "inbox_complete", """
			{"inboxId":"%s","changes":[
			 {"type":"CREATE","ref":"p1","title":"새 문서","summary":"요약","body":"본문","tagIds":[%d]},
			 {"type":"LINK","fromRef":"p1","toId":"%s","relation":"PART_OF"}
			]}""".formatted(inbox, tag, existing))
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.inboxId").value(inbox))
			.andExpect(jsonPath("$.result.structuredContent.applied[0].type").value("CREATE"))
			.andExpect(jsonPath("$.result.structuredContent.applied[0].ref").value("p1"))
			.andExpect(jsonPath("$.result.structuredContent.applied[0].id").isNotEmpty())
			.andExpect(jsonPath("$.result.structuredContent.applied[0].operation").value("CREATE"))
			.andExpect(jsonPath("$.result.structuredContent.applied[1].type").value("LINK"))
			.andExpect(jsonPath("$.result.structuredContent.applied[1].toId").value(existing.toString()))
			.andExpect(jsonPath("$.result.structuredContent.applied[1].relation").value("PART_OF"))
			.andExpect(jsonPath("$.result.structuredContent.applied[1].operation").value("CREATE"));
		assertThat(inboxStatus(inbox)).isEqualTo("COMPLETED");
	}

	@Test
	@DisplayName("changes를 생략하면 변경 없이 완료한다")
	void completeWithoutChanges() throws Exception {
		String curator = curator();
		String inbox = submit("제목", "본문");
		call(curator, "inbox_claim", "{}");

		call(curator, "inbox_complete", """
			{"inboxId":"%s"}""".formatted(inbox))
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.applied").isEmpty());
		assertThat(inboxStatus(inbox)).isEqualTo("COMPLETED");
	}

	@Test
	@DisplayName("잘못된 변경은 도구 오류이고 항목은 PROCESSING으로 남는다")
	void invalidChangeIsToolError() throws Exception {
		String curator = curator();
		String inbox = submit("제목", "본문");
		call(curator, "inbox_claim", "{}");

		call(curator, "inbox_complete", """
			{"inboxId":"%s","changes":[
			 {"type":"LINK","fromRef":"없음","toRef":"없음2","relation":"RELATED"}
			]}""".formatted(inbox))
			.andExpect(jsonPath("$.result.isError").value(true));
		call(curator, "inbox_complete", """
			{"inboxId":"%s","changes":[{"type":"UPDATE","id":"%s","title":"x"}]}"""
			.formatted(inbox, UUID.randomUUID()))
			.andExpect(jsonPath("$.result.isError").value(true));
		assertThat(inboxStatus(inbox)).isEqualTo("PROCESSING");
	}

	@Test
	@DisplayName("type이 없는 변경은 도구 오류이다")
	void missingTypeIsToolError() throws Exception {
		String curator = curator();
		String inbox = submit("제목", "본문");
		call(curator, "inbox_claim", "{}");

		call(curator, "inbox_complete", """
			{"inboxId":"%s","changes":[{"title":"x"}]}""".formatted(inbox))
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("inbox_reject는 항목을 REJECTED로 확정한다")
	void rejectMarksRejected() throws Exception {
		String curator = curator();
		String inbox = submit("제목", "본문");
		call(curator, "inbox_claim", "{}");

		call(curator, "inbox_reject", """
			{"inboxId":"%s","reason":"중복"}""".formatted(inbox))
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.status").value("REJECTED"));
		assertThat(inboxStatus(inbox)).isEqualTo("REJECTED");
	}

	@Test
	@DisplayName("사유가 비어 있는 reject는 도구 오류이다")
	void rejectWithoutReasonIsToolError() throws Exception {
		String curator = curator();
		String inbox = submit("제목", "본문");
		call(curator, "inbox_claim", "{}");

		call(curator, "inbox_reject", """
			{"inboxId":"%s","reason":" "}""".formatted(inbox))
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("inbox_fail은 시도가 남아 있으면 PENDING으로 돌려놓는다")
	void failReturnsToPending() throws Exception {
		String curator = curator();
		String inbox = submit("제목", "본문");
		call(curator, "inbox_claim", "{}");

		call(curator, "inbox_fail", """
			{"inboxId":"%s","errorMessage":"LLM 오류"}""".formatted(inbox))
			.andExpect(jsonPath("$.result.isError").value(false))
			.andExpect(jsonPath("$.result.structuredContent.status").value("PENDING"));
		assertThat(inboxStatus(inbox)).isEqualTo("PENDING");
	}

	@Test
	@DisplayName("claim하지 않은 항목을 처리하면 도구 오류이다")
	void processingUnclaimedItemIsToolError() throws Exception {
		String inbox = submit("제목", "본문");

		call(curator(), "inbox_complete", """
			{"inboxId":"%s"}""".formatted(inbox))
			.andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("curation:process 권한이 없으면 모든 큐레이션 도구가 도구 오류이다")
	void requiresCurationPermission() throws Exception {
		String submitter = token(Set.of(Permission.INGESTION_SUBMIT, Permission.KNOWLEDGE_READ));
		String id = UUID.randomUUID().toString();

		call(submitter, "inbox_claim", "{}").andExpect(jsonPath("$.result.isError").value(true));
		call(submitter, "inbox_complete", """
			{"inboxId":"%s"}""".formatted(id)).andExpect(jsonPath("$.result.isError").value(true));
		call(submitter, "inbox_reject", """
			{"inboxId":"%s","reason":"x"}""".formatted(id)).andExpect(jsonPath("$.result.isError").value(true));
		call(submitter, "inbox_fail", """
			{"inboxId":"%s","errorMessage":"x"}""".formatted(id)).andExpect(jsonPath("$.result.isError").value(true));
	}

	@Test
	@DisplayName("큐레이터 권한만으로는 inbox_submit을 쓸 수 없다")
	void curatorCannotSubmit() throws Exception {
		call(curator(), "inbox_submit", """
			{"content":"본문"}""").andExpect(jsonPath("$.result.isError").value(true));
	}

	private String curator() {
		return token(Set.of(Permission.CURATION_PROCESS));
	}

	private String submit(String title, String content) throws Exception {
		String body = call(token(Set.of(Permission.INGESTION_SUBMIT)), "inbox_submit", """
			{"title":"%s","content":"%s"}""".formatted(title, content))
			.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.result.structuredContent.id");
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
		UUID agentId = administration.createAgent("curation-" + UUID.randomUUID(), null, permissions);
		return administration.issueToken(agentId, null).token();
	}

	private String inboxStatus(String id) {
		return jdbc.sql("select status from ingestion.inbox where id = :id")
			.param("id", UUID.fromString(id)).query(String.class).single();
	}

	private UUID document(String title) {
		return jdbc.sql("INSERT INTO knowledge.document (title, summary, body) VALUES (?, '요약', '본문') RETURNING id")
			.param(title).query(UUID.class).single();
	}

	private int tag(String name) {
		return jdbc.sql("""
				INSERT INTO knowledge.tag (name) VALUES (?)
				ON CONFLICT (name) DO UPDATE SET name = EXCLUDED.name RETURNING id
				""").param(name).query(Integer.class).single();
	}
}
