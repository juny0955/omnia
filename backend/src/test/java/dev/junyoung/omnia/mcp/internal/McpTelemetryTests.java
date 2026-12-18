package dev.junyoung.omnia.mcp.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.telemetry.McpCall;
import dev.junyoung.omnia.telemetry.McpCallRecorder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("MCP 호출 계측")
class McpTelemetryTests {
	@Autowired MockMvc mvc;
	@Autowired AgentAdministration agents;
	@MockitoBean McpCallRecorder recorder;

	@Test
	@DisplayName("성공과 실패와 권한 거부를 구분하고 결과 수를 센다")
	void recordsSuccessFailureAndDenial() throws Exception {
		UUID id = agents.createAgent("telemetry-" + UUID.randomUUID(), null, Set.of(Permission.KNOWLEDGE_READ));
		String token = agents.issueToken(id, null).token();
		call(token, "knowledge_search", "{\"query\":\"없는 문서\"}").andExpect(jsonPath("$.result.isError").value(false));
		call(token, "knowledge_search", "{}").andExpect(jsonPath("$.result.isError").value(true));
		UUID deniedId = agents.createAgent("telemetry-" + UUID.randomUUID(), null, Set.of(Permission.INGESTION_SUBMIT));
		call(agents.issueToken(deniedId, null).token(), "knowledge_tags", "{}").andExpect(jsonPath("$.result.isError").value(true));
		var calls = ArgumentCaptor.forClass(McpCall.class);
		verify(recorder, times(3)).record(calls.capture());
		var values = calls.getAllValues();
		assertThat(values.get(0).status()).isEqualTo(McpCall.Status.SUCCEEDED);
		assertThat(values.get(0).agentId()).isEqualTo(id);
		assertThat(values.get(0).requestBytes()).isEqualTo("{\"query\":\"없는 문서\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
		assertThat(values.get(0).responseBytes()).isZero();
		assertThat(values.get(1).responseBytes()).isPositive();
		assertThat(values.get(1).status()).isEqualTo(McpCall.Status.FAILED);
		assertThat(values.get(2).status()).isEqualTo(McpCall.Status.DENIED);
		assertThat(values.get(2).errorType()).contains("DeniedException");
		assertThat(values.get(1).errorType()).isNotNull();
		assertThat(values.get(0).resultCount()).isZero();
		assertThat(ToolObservation.CURRENT.get()).isNull();
	}

	@Test
	@DisplayName("기록 실패에도 도구 응답을 유지한다")
	void preservesResponseWhenRecordingFails() throws Exception {
		UUID id = agents.createAgent("telemetry-" + UUID.randomUUID(), null, Set.of(Permission.KNOWLEDGE_READ));
		doThrow(new IllegalStateException()).when(recorder).record(any());
		call(agents.issueToken(id, null).token(), "knowledge_tags", "{}").andExpect(jsonPath("$.result.isError").value(false));
	}

	private org.springframework.test.web.servlet.ResultActions call(String token, String tool, String arguments) throws Exception {
		return mvc.perform(post("/mcp").header("Authorization", "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content("""
				{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"%s","arguments":%s}}""".formatted(tool, arguments)));
	}
}
