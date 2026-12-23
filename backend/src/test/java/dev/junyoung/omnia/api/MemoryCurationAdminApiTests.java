package dev.junyoung.omnia.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;
import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.curation.internal.service.LearningStep;
import dev.junyoung.omnia.curation.internal.service.MemoryMaintenanceStep;
import dev.junyoung.omnia.memory.learning.LearningReport;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("관리 API: 메모리 큐레이션")
class MemoryCurationAdminApiTests {
	private static final String BASE = "/api/admin/curation/memory";
	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore tokens;
	@Autowired JdbcClient jdbc;
	@MockitoBean LearningStep learning;
	@MockitoBean MemoryMaintenanceStep maintenance;

	private String auth() { return "Bearer " + tokens.issue().token(); }

	@BeforeEach
	@AfterEach
	void clear() throws Exception {
		when(maintenance.run(any(), any())).thenReturn(new MemoryMaintenanceStep.Result(0, 0));
		jdbc.sql("DELETE FROM curation.memory_run").update();
		jdbc.sql("UPDATE curation.memory_setting SET enabled = false, llm_model_id = null, cron = null, zone = 'UTC', timeout_seconds = 300").update();
	}

	@Test
	@DisplayName("설정은 인증과 입력 검증을 거쳐 독립적으로 갱신한다")
	void setting() throws Exception {
		mvc.perform(get(BASE + "/settings")).andExpect(status().isUnauthorized());
		mvc.perform(put(BASE + "/settings").header(HttpHeaders.AUTHORIZATION, auth()).contentType(MediaType.APPLICATION_JSON)
			.content("{\"enabled\":true,\"timeoutSeconds\":5}")).andExpect(status().isBadRequest());
		UUID model = UUID.randomUUID();
		String body = """
			{"enabled":true,"llmModelId":"%s","cron":"0 0 * * * *","timeoutSeconds":15}
			""".formatted(model);
		mvc.perform(put(BASE + "/settings").header(HttpHeaders.AUTHORIZATION, auth()).contentType(MediaType.APPLICATION_JSON)
			.content(body)).andExpect(status().isNoContent());
		String setting = mvc.perform(get(BASE + "/settings").header(HttpHeaders.AUTHORIZATION, auth()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<String>read(setting, "$.llmModelId")).isEqualTo(model.toString());
		assertThat(JsonPath.<String>read(setting, "$.zone")).isEqualTo("UTC");
		assertThat(jdbc.sql("SELECT enabled FROM curation.setting").query(Boolean.class).single()).isFalse();
	}

	@Test
	@DisplayName("수동 실행을 시작하고 실행 중 중복 요청을 거부한다")
	void manualRun() throws Exception {
		UUID model = UUID.randomUUID();
		jdbc.sql("UPDATE curation.memory_setting SET enabled = true, llm_model_id = ?").param(model).update();
		var entered = new CountDownLatch(1);
		var release = new CountDownLatch(1);
		when(learning.run(any(), any())).thenAnswer(inv -> {
			entered.countDown();
			if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("test timeout");
			return LearningReport.EMPTY;
		});
		String started = mvc.perform(post(BASE + "/runs").header(HttpHeaders.AUTHORIZATION, auth()))
			.andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
		UUID id = UUID.fromString(JsonPath.read(started, "$.id"));
		try {
			assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
			String error = mvc.perform(post(BASE + "/runs").header(HttpHeaders.AUTHORIZATION, auth()))
				.andExpect(status().isConflict()).andReturn().getResponse().getContentAsString();
			assertThat(JsonPath.<String>read(error, "$.detail")).contains("실행 중");
		} finally {
			release.countDown();
		}
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while ("RUNNING".equals(jdbc.sql("SELECT status FROM curation.memory_run WHERE id = ?").param(id).query(String.class).single())
			&& System.nanoTime() < deadline) Thread.sleep(20);
		assertThat(jdbc.sql("SELECT status FROM curation.memory_run WHERE id = ?").param(id).query(String.class).single()).isEqualTo("SKIPPED");
	}

	@Test
	@DisplayName("Inbox 실패와 메모리 실패는 서로의 실행 상태를 바꾸지 않는다")
	void failuresAreIndependent() throws Exception {
		UUID inboxRun = UUID.randomUUID();
		jdbc.sql("INSERT INTO curation.run (id, trigger_type, status, finished_at) VALUES (?, 'MANUAL', 'FAILED', now())")
			.param(inboxRun).update();
		jdbc.sql("UPDATE curation.memory_setting SET enabled = true, llm_model_id = ?").param(UUID.randomUUID()).update();
		try {
			when(learning.run(any(), any())).thenReturn(LearningReport.EMPTY);
			UUID memoryRun = startAndWait();
			assertThat(jdbc.sql("SELECT status FROM curation.memory_run WHERE id = ?").param(memoryRun).query(String.class).single()).isEqualTo("SKIPPED");
			assertThat(jdbc.sql("SELECT status FROM curation.run WHERE id = ?").param(inboxRun).query(String.class).single()).isEqualTo("FAILED");
			jdbc.sql("UPDATE curation.run SET status = 'SUCCEEDED' WHERE id = ?").param(inboxRun).update();
			when(learning.run(any(), any())).thenReturn(new LearningReport(1, 0, 0, 0, 0, 0, 0, 1, "모델 오류"));
			UUID failed = startAndWait();
			assertThat(jdbc.sql("SELECT status FROM curation.memory_run WHERE id = ?").param(failed).query(String.class).single()).isEqualTo("FAILED");
			assertThat(jdbc.sql("SELECT status FROM curation.run WHERE id = ?").param(inboxRun).query(String.class).single()).isEqualTo("SUCCEEDED");
		} finally {
			jdbc.sql("DELETE FROM curation.run WHERE id = ?").param(inboxRun).update();
		}
	}

	private UUID startAndWait() throws Exception {
		String body = mvc.perform(post(BASE + "/runs").header(HttpHeaders.AUTHORIZATION, auth()))
			.andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
		UUID id = UUID.fromString(JsonPath.read(body, "$.id"));
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while ("RUNNING".equals(jdbc.sql("SELECT status FROM curation.memory_run WHERE id = ?").param(id).query(String.class).single())
			&& System.nanoTime() < deadline) Thread.sleep(20);
		return id;
	}

	@Test
	@DisplayName("목록과 상세에 단계별 결과와 실패 사유를 보여준다")
	void history() throws Exception {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
			INSERT INTO curation.memory_run (id, trigger_type, timeout_seconds, status, learning_status, learning_result,
			learning_error, maintenance_status, maintenance_result, started_at, finished_at)
			VALUES (?, 'MANUAL', 20, 'FAILED', 'FAILED', '{"failed":1}', '모델 오류', 'SUCCEEDED', '{"proposed":2}', now(), now())
			""").param(id).update();
		String detail = mvc.perform(get(BASE + "/runs/" + id).header(HttpHeaders.AUTHORIZATION, auth()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<Integer>read(detail, "$.learningResult.failed")).isEqualTo(1);
		assertThat(JsonPath.<String>read(detail, "$.learningError")).isEqualTo("모델 오류");
		assertThat(JsonPath.<Integer>read(detail, "$.maintenanceResult.proposed")).isEqualTo(2);
		String list = mvc.perform(get(BASE + "/runs?status=FAILED&limit=1").header(HttpHeaders.AUTHORIZATION, auth()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<String>read(list, "$[0].id")).isEqualTo(id.toString());
		jdbc.sql("""
			INSERT INTO curation.memory_run (id, trigger_type, timeout_seconds, status, learning_status, maintenance_status,
			maintenance_result, started_at, finished_at)
			VALUES (?, 'MANUAL', 20, 'SKIPPED', 'SKIPPED', 'SKIPPED', '{"analyzed":0,"proposed":0}', now(), now())
			""").param(UUID.randomUUID()).update();
		String skipped = mvc.perform(get(BASE + "/runs?status=SKIPPED").header(HttpHeaders.AUTHORIZATION, auth()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<Integer>read(skipped, "$.length()")).isEqualTo(1);
		assertThat(JsonPath.<String>read(skipped, "$[0].learningStatus")).isEqualTo("SKIPPED");
		mvc.perform(get(BASE + "/runs/" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, auth())).andExpect(status().isNotFound());
		mvc.perform(get(BASE + "/runs?limit=0").header(HttpHeaders.AUTHORIZATION, auth())).andExpect(status().isBadRequest());
	}
}
