package dev.junyoung.omnia.telemetry.internal.recording;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.jooq.Batch;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.telemetry.McpCall;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("MCP 비동기 기록")
class AsyncMcpCallRecorderTests {
	@Autowired DSLContext dsl;
	@Autowired JdbcClient jdbc;

	@Test
	@DisplayName("호출 정보와 서버 버전을 저장하고 종료 시 큐를 비운다")
	void savesAndDrainsOnShutdown() throws Exception {
		var recorder = new AsyncMcpCallRecorder(dsl, "v1.2.3");
		var call = new McpCall("test_telemetry", null, McpCall.Status.SUCCEEDED, null, 12, 8, 16, 0, Instant.now());
		recorder.record(call);
		recorder.close();
		var row = jdbc.sql("select server_version, result_count, duration_ms from telemetry.mcp_call where tool_name = 'test_telemetry'").query().singleRow();
		assertThat(row.get("server_version")).isEqualTo("v1.2.3");
		assertThat(row.get("result_count")).isEqualTo(0);
		assertThat(row.get("duration_ms")).isEqualTo(12L);
	}

	@Test
	@DisplayName("큐가 가득 차면 새 기록을 버리고 횟수를 센다")
	void dropsWhenQueueIsFull() throws Exception {
		DSLContext blocked = spy(DSL.using(SQLDialect.POSTGRES));
		CountDownLatch entered = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		Batch batch = mock(Batch.class);
		doAnswer(invocation -> {
			entered.countDown();
			release.await();
			return batch;
		}).when(blocked).batch(anyCollection());
		var recorder = new AsyncMcpCallRecorder(blocked, "dev");
		var call = new McpCall("test", null, McpCall.Status.SUCCEEDED, null, 0, 0, 0, null, Instant.now());
		try {
			recorder.record(call);
			assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
			for (int i = 0; i < 10_001; i++) recorder.record(call);
			var field = AsyncMcpCallRecorder.class.getDeclaredField("dropped");
			field.setAccessible(true);
			assertThat(((java.util.concurrent.atomic.AtomicLong) field.get(recorder)).get()).isEqualTo(1);
		} finally {
			release.countDown();
			recorder.close();
		}
	}
}
