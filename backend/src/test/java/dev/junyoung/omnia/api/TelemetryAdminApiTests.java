package dev.junyoung.omnia.api;

import static dev.junyoung.omnia.telemetry.internal.persistence.jooq.Tables.MCP_CALL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.telemetry.internal.retention.McpTelemetryRetention;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: MCP 텔레메트리")
class TelemetryAdminApiTests {
	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore tokens;
	@Autowired DSLContext db;
	@Autowired AgentAdministration agents;
	@Autowired McpTelemetryRetention retention;

	@Test
	@DisplayName("도구와 에이전트 및 시간대별 통계를 집계한다")
	void summarizesCalls() throws Exception {
		UUID agent = agents.createAgent(AgentType.EXTERNAL, "telemetry-test", "", Set.of());
		UUID deleted = UUID.randomUUID();
		insert("knowledge_search", agent, "SUCCEEDED", 10, 100, 0, "2026-01-01T14:59:00Z");
		insert("knowledge_search", agent, "FAILED", 30, 300, 2, "2026-01-01T15:00:00Z");
		insert("knowledge_search", null, "DENIED", 50, 500, null, "2026-01-02T00:00:00Z");
		insert("other", deleted, "SUCCEEDED", 100, 100, null, "2026-01-02T01:00:00Z");
		insert("other", null, "SUCCEEDED", 1, 1, null, "2026-01-03T00:00:00Z");
		mvc.perform(get("/api/admin/telemetry/mcp").header(HttpHeaders.AUTHORIZATION, auth())
			.param("from", "2026-01-01T00:00:00Z").param("to", "2026-01-03T00:00:00Z")
			.param("zone", "Asia/Seoul"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.total").value(4))
			.andExpect(jsonPath("$.failed").value(1)).andExpect(jsonPath("$.denied").value(1))
			.andExpect(jsonPath("$.tools[0].tool").value("knowledge_search"))
			.andExpect(jsonPath("$.tools[0].calls").value(3)).andExpect(jsonPath("$.tools[0].failed").value(1))
			.andExpect(jsonPath("$.tools[0].denied").value(1)).andExpect(jsonPath("$.tools[0].p50Ms").value(30))
			.andExpect(jsonPath("$.tools[0].p95Ms").value(48)).andExpect(jsonPath("$.tools[0].avgResponseBytes").value(300))
			.andExpect(jsonPath("$.agents[0].agentName").value("telemetry-test"))
			.andExpect(jsonPath("$.agents[?(@.agentId == null)].calls").value(1))
			.andExpect(jsonPath("$.agents[?(@.agentId == '" + deleted + "' && @.agentName == null)]").exists())
			.andExpect(jsonPath("$.daily[0].date").value("2026-01-01"))
			.andExpect(jsonPath("$.daily[0].calls").value(1))
			.andExpect(jsonPath("$.daily[1].date").value("2026-01-02"))
			.andExpect(jsonPath("$.daily[1].calls").value(3))
			.andExpect(jsonPath("$.daily[1].failed").value(1)).andExpect(jsonPath("$.daily[1].denied").value(1))
			.andExpect(jsonPath("$.search.calls").value(3)).andExpect(jsonPath("$.search.empty").value(1));
	}

	@Test
	@DisplayName("잘못된 기간과 시간대를 거부한다")
	void rejectsInvalidInput() throws Exception {
		String[][] params = {{"from", "bad"}, {"zone", "Bad/Zone"},
			{"from", "2026-01-01T00:00:00Z", "to", "2026-01-01T00:00:00Z"},
			{"from", "2026-01-01T00:00:00Z", "to", "2026-04-02T00:00:00Z"}};
		for (String[] pair : params) {
			var request = get("/api/admin/telemetry/mcp").header(HttpHeaders.AUTHORIZATION, auth());
			for (int i = 0; i < pair.length; i += 2) request.param(pair[i], pair[i + 1]);
			mvc.perform(request).andExpect(status().isBadRequest());
		}
	}

	@Test
	@DisplayName("90일 지난 호출만 배치로 삭제한다")
	void deletesExpiredCalls() {
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		for (int i = 0; i < 1001; i++) insert("old", null, "SUCCEEDED", 1, 1, null, now.minusDays(91).toString());
		insert("new", null, "SUCCEEDED", 1, 1, null, now.minusDays(89).toString());
		retention.clean();
		assertThat(db.fetchCount(MCP_CALL, MCP_CALL.TOOL_NAME.eq("old"))).isZero();
		assertThat(db.fetchCount(MCP_CALL, MCP_CALL.TOOL_NAME.eq("new"))).isEqualTo(1);
	}

	private String auth() { return "Bearer " + tokens.issue().token(); }

	private void insert(String tool, UUID agent, String state, long duration, int bytes, Integer count, String time) {
		db.insertInto(MCP_CALL).set(MCP_CALL.ID, UUID.randomUUID()).set(MCP_CALL.TOOL_NAME, tool)
			.set(MCP_CALL.AGENT_ID, agent).set(MCP_CALL.STATUS, state).set(MCP_CALL.DURATION_MS, duration)
			.set(MCP_CALL.REQUEST_BYTES, 0).set(MCP_CALL.RESPONSE_BYTES, bytes).set(MCP_CALL.RESULT_COUNT, count)
			.set(MCP_CALL.SERVER_VERSION, "test").set(MCP_CALL.CREATED_AT, OffsetDateTime.parse(time)).execute();
	}
}
