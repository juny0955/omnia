package dev.junyoung.omnia.telemetry.internal.retention;

import static dev.junyoung.omnia.telemetry.internal.persistence.jooq.Tables.MCP_CALL;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.jooq.DSLContext;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class McpTelemetryRetention {
	private static final int RETENTION_DAYS = 90;
	private static final int BATCH_SIZE = 1000;
	private final DSLContext db;

	@Scheduled(cron = "0 0 3 * * *", zone = "UTC")
	public void clean() {
		OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(RETENTION_DAYS);
		int deleted;
		do {
			deleted = db.deleteFrom(MCP_CALL).where(MCP_CALL.ID.in(db.select(MCP_CALL.ID).from(MCP_CALL)
				.where(MCP_CALL.CREATED_AT.lt(cutoff)).orderBy(MCP_CALL.CREATED_AT).limit(BATCH_SIZE))).execute();
		} while (deleted == BATCH_SIZE);
	}
}
