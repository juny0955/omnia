package dev.junyoung.omnia.mcp.curation;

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
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("큐레이션 도구 계약")
class CurationToolContractTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@Test
	@DisplayName("도구 목록에 큐레이션 도구 넷이 설명과 함께 노출된다")
	void listsCurationTools() throws Exception {
		List<Map<String, Object>> tools = tools().stream()
			.filter(tool -> ((String) tool.get("name")).startsWith("inbox_")).toList();

		assertThat(tools).extracting(tool -> tool.get("name"))
			.contains("inbox_claim", "inbox_complete", "inbox_reject", "inbox_fail");
		assertThat(tools).allSatisfy(tool -> assertThat((String) tool.get("description")).isNotBlank());
	}

	@Test
	@DisplayName("inbox_claim은 입력이 없고 claimed만 필수 출력이다")
	void claimShape() throws Exception {
		assertThat(properties(schema("inbox_claim", "inputSchema"))).isEmpty();
		Map<String, Object> output = schema("inbox_claim", "outputSchema");

		assertThat(properties(output)).containsOnlyKeys("claimed", "item");
		assertThat(required(output)).containsExactly("claimed");
	}

	@Test
	@DisplayName("inbox_complete는 inboxId만 필수이고 변경은 type만 필수이다")
	void completeShape() throws Exception {
		Map<String, Object> input = schema("inbox_complete", "inputSchema");
		Map<String, Object> change = items(properties(input).get("changes"));

		assertThat(required(input)).containsExactly("inboxId");
		assertThat(required(change)).containsExactly("type");
		assertThat(properties(change)).containsOnlyKeys("type", "ref", "id", "title", "summary", "body",
			"tagIds", "newTagNames", "metadata", "fromId", "fromRef", "toId", "toRef", "relation");
		assertThat(enumOf(properties(change).get("type"))).containsExactly("CREATE", "UPDATE", "LINK");
	}

	@Test
	@DisplayName("입력 스키마는 $ref를 쓰지 않는다")
	void inputSchemasAvoidReferences() throws Exception {
		for (String name : List.of("inbox_claim", "inbox_complete", "inbox_reject", "inbox_fail")) {
			assertThat(schema(name, "inputSchema").toString()).doesNotContain("$ref", "$defs");
		}
	}

	@Test
	@DisplayName("큐레이션 도구는 에이전트 id를 입력으로 받지 않는다")
	void toolsDoNotAcceptAgentId() throws Exception {
		for (String name : List.of("inbox_claim", "inbox_complete", "inbox_reject", "inbox_fail")) {
			assertThat(properties(schema(name, "inputSchema"))).doesNotContainKeys("agentId", "processedBy");
		}
		assertThat(required(schema("inbox_reject", "inputSchema"))).containsExactlyInAnyOrder("inboxId", "reason");
		assertThat(required(schema("inbox_fail", "inputSchema"))).containsExactlyInAnyOrder("inboxId", "errorMessage");
	}

	@Test
	@DisplayName("큐레이션 도구는 쓰기 도구이며 파괴적이지 않다")
	void declaresAnnotations() throws Exception {
		for (String name : List.of("inbox_claim", "inbox_complete", "inbox_reject", "inbox_fail")) {
			assertThat(annotations(name))
				.containsEntry("readOnlyHint", false)
				.containsEntry("destructiveHint", false)
				.containsEntry("openWorldHint", false);
		}
	}

	private List<Map<String, Object>> tools() throws Exception {
		UUID agentId = administration.createAgent("tool-" + UUID.randomUUID(), null, Set.of(Permission.CURATION_PROCESS));
		String token = administration.issueToken(agentId, null).token();
		String body = mvc.perform(post("/mcp")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
				.content("""
					{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}"""))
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

	@SuppressWarnings("unchecked")
	private Map<String, Object> properties(Object schema) {
		return (Map<String, Object>) ((Map<String, Object>) schema).get("properties");
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> items(Object arraySchema) {
		return (Map<String, Object>) ((Map<String, Object>) arraySchema).get("items");
	}

	@SuppressWarnings("unchecked")
	private List<String> enumOf(Object schema) {
		return (List<String>) ((Map<String, Object>) schema).get("enum");
	}
}
