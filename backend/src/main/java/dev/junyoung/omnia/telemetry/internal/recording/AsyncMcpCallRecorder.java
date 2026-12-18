package dev.junyoung.omnia.telemetry.internal.recording;

import static dev.junyoung.omnia.telemetry.internal.persistence.jooq.tables.McpCall.MCP_CALL;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.jooq.DSLContext;
import org.jooq.Query;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.telemetry.McpCall;
import dev.junyoung.omnia.telemetry.McpCallRecorder;
import jakarta.annotation.PreDestroy;

@Component
class AsyncMcpCallRecorder implements McpCallRecorder {
	private static final Logger log = LoggerFactory.getLogger(AsyncMcpCallRecorder.class);
	private final BlockingQueue<McpCall> queue = new ArrayBlockingQueue<>(10_000);
	private final AtomicLong dropped = new AtomicLong();
	private final DSLContext dsl;
	private final String version;
	private final Thread worker;
	private volatile boolean running = true;

	AsyncMcpCallRecorder(DSLContext dsl, @Value("${omnia.version:dev}") String version) {
		this.dsl = dsl;
		this.version = version;
		worker = Thread.ofPlatform().name("mcp-telemetry").daemon().start(this::run);
	}

	@Override
	public void record(McpCall call) {
		if (!queue.offer(call)) {
			long count = dropped.incrementAndGet();
			if (count == 1 || count % 1000 == 0) log.warn("MCP 계측 큐가 가득 차 {}건을 버렸다", count);
		}
	}

	private void run() {
		while (running || !queue.isEmpty()) {
			try {
				McpCall first = queue.poll(200, TimeUnit.MILLISECONDS);
				if (first == null) continue;
				List<McpCall> batch = new ArrayList<>();
				batch.add(first);
				queue.drainTo(batch, 499);
				insert(batch);
			} catch (InterruptedException e) {
				if (running) log.warn("MCP 계측 작업자가 중단됐다", e);
			} catch (Exception e) {
				log.warn("MCP 계측 저장에 실패했다", e);
			}
		}
	}

	private void insert(List<McpCall> calls) {
		List<Query> queries = calls.stream().map(call -> (Query) dsl.insertInto(MCP_CALL)
			.set(MCP_CALL.ID, UUID.randomUUID())
			.set(MCP_CALL.TOOL_NAME, call.toolName())
			.set(MCP_CALL.AGENT_ID, call.agentId())
			.set(MCP_CALL.STATUS, call.status().name())
			.set(MCP_CALL.ERROR_TYPE, call.errorType())
			.set(MCP_CALL.DURATION_MS, call.durationMs())
			.set(MCP_CALL.REQUEST_BYTES, call.requestBytes())
			.set(MCP_CALL.RESPONSE_BYTES, call.responseBytes())
			.set(MCP_CALL.RESULT_COUNT, call.resultCount())
			.set(MCP_CALL.SERVER_VERSION, version)
			.set(MCP_CALL.CREATED_AT, OffsetDateTime.ofInstant(call.startedAt(), ZoneOffset.UTC))).toList();
		dsl.batch(queries).execute();
	}

	@PreDestroy
	void close() throws InterruptedException {
		running = false;
		worker.interrupt();
		worker.join(5000);
	}
}
