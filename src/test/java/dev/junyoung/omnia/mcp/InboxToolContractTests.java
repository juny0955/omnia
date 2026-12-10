package dev.junyoung.omnia.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.AgentAdministration;
import dev.junyoung.omnia.agent.Permission;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("Inbox 도구 계약")
class InboxToolContractTests {

	private static final String LIST_TOOLS = """
		{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}
		""";

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Test
	@DisplayName("도구 목록에 두 도구가 이름과 설명과 함께 노출된다")
	void listsToolsWithNameAndDescription() throws Exception {
		List<Map<String, Object>> tools = tools();

		assertThat(tools).extracting(tool -> tool.get("name")).containsExactlyInAnyOrder("inbox_submit", "inbox_status");
		assertThat(tools).allSatisfy(tool -> assertThat((String) tool.get("description")).isNotBlank());
	}

	@Test
	@DisplayName("inbox_submit은 content만 필수이고 submittedBy는 입력으로 받지 않는다")
	void submitOnlyContentIsRequired() throws Exception {
		Map<String, Object> schema = schema("inbox_submit", "inputSchema");

		assertThat(required(schema)).containsExactly("content");
		assertThat(properties(schema)).containsKeys("content", "title", "contentType", "metadata")
			.doesNotContainKey("submittedBy");
	}

	@Test
	@DisplayName("inbox_submit은 쓰기 도구이며 파괴적이지 않고 멱등하지 않다")
	void submitDeclaresAnnotations() throws Exception {
		assertThat(annotations("inbox_submit"))
			.containsEntry("readOnlyHint", false)
			.containsEntry("destructiveHint", false)
			.containsEntry("idempotentHint", false)
			.containsEntry("openWorldHint", false);
	}

	@Test
	@DisplayName("inbox_submit의 출력은 id만 가진다")
	void submitOutputHasOnlyId() throws Exception {
		assertThat(properties(schema("inbox_submit", "outputSchema"))).containsOnlyKeys("id");
	}

	@Test
	@DisplayName("inbox_status는 id만 입력으로 받는다")
	void statusRequiresOnlyId() throws Exception {
		Map<String, Object> schema = schema("inbox_status", "inputSchema");

		assertThat(required(schema)).containsExactly("id");
		assertThat(properties(schema)).containsOnlyKeys("id");
	}

	@Test
	@DisplayName("inbox_status는 읽기 전용이며 멱등하다")
	void statusDeclaresAnnotations() throws Exception {
		assertThat(annotations("inbox_status"))
			.containsEntry("readOnlyHint", true)
			.containsEntry("destructiveHint", false)
			.containsEntry("idempotentHint", true)
			.containsEntry("openWorldHint", false);
	}

	@Test
	@DisplayName("inbox_status의 출력은 id와 상태와 시각을 가지며 processedAt은 필수가 아니다")
	void statusOutputShape() throws Exception {
		Map<String, Object> output = schema("inbox_status", "outputSchema");

		assertThat(properties(output)).containsOnlyKeys("id", "status", "createdAt", "processedAt");
		assertThat(required(output)).containsExactlyInAnyOrder("id", "status", "createdAt");
	}

	private List<Map<String, Object>> tools() throws Exception {
		UUID agentId = administration.createAgent("tool-" + UUID.randomUUID(), null, Set.of(Permission.INGESTION_SUBMIT));
		String token = administration.issueToken(agentId, null).token();
		String body = mvc.perform(post("/mcp")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
				.content(LIST_TOOLS))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.result.tools");
	}

	private Map<String, Object> tool(String name) throws Exception {
		return tools().stream().filter(tool -> name.equals(tool.get("name"))).findFirst().orElseThrow();
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> schema(String tool, String key) throws Exception {
		return (Map<String, Object>) tool(tool).get(key);
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> annotations(String tool) throws Exception {
		return (Map<String, Object>) tool(tool).get("annotations");
	}

	@SuppressWarnings("unchecked")
	private List<String> required(Map<String, Object> schema) {
		return (List<String>) schema.get("required");
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> properties(Map<String, Object> schema) {
		return (Map<String, Object>) schema.get("properties");
	}
}
