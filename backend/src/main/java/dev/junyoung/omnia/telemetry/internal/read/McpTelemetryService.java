package dev.junyoung.omnia.telemetry.internal.read;

import static dev.junyoung.omnia.telemetry.internal.persistence.jooq.Tables.MCP_CALL;
import static org.jooq.impl.DSL.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.telemetry.read.McpTelemetry;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class McpTelemetryService implements McpTelemetry {
	private final DSLContext db;

	@Override
	public Summary summarize(Instant from, Instant to, ZoneId zone) {
		Condition range = MCP_CALL.CREATED_AT.ge(OffsetDateTime.ofInstant(from, ZoneOffset.UTC))
			.and(MCP_CALL.CREATED_AT.lt(OffsetDateTime.ofInstant(to, ZoneOffset.UTC)));
		Field<Integer> calls = count();
		Field<Integer> failed = count().filterWhere(MCP_CALL.STATUS.eq("FAILED"));
		Field<Integer> denied = count().filterWhere(MCP_CALL.STATUS.eq("DENIED"));
		var totals = db.select(calls, failed, denied).from(MCP_CALL).where(range).fetchOne();
		Field<Double> p50 = field("percentile_cont(0.5) within group (order by {0})", Double.class, MCP_CALL.DURATION_MS);
		Field<Double> p95 = field("percentile_cont(0.95) within group (order by {0})", Double.class, MCP_CALL.DURATION_MS);
		Field<Double> avgBytes = avg(MCP_CALL.RESPONSE_BYTES).cast(Double.class);
		List<Tool> tools = db.select(MCP_CALL.TOOL_NAME, calls, failed, denied, p50, p95, avgBytes)
			.from(MCP_CALL).where(range).groupBy(MCP_CALL.TOOL_NAME).orderBy(calls.desc(), MCP_CALL.TOOL_NAME)
			.fetch(r -> new Tool(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(), r.value7()));
		List<Agent> agents = db.select(MCP_CALL.AGENT_ID, calls, failed, denied).from(MCP_CALL).where(range)
			.groupBy(MCP_CALL.AGENT_ID).orderBy(calls.desc(), MCP_CALL.AGENT_ID)
			.fetch(r -> new Agent(r.value1(), r.value2(), r.value3(), r.value4()));
		Field<LocalDate> date = field("cast({0} at time zone {1} as date)", LocalDate.class, MCP_CALL.CREATED_AT, inline(zone.getId()));
		List<Day> daily = db.select(date, calls, failed, denied).from(MCP_CALL).where(range)
			.groupBy(date).orderBy(date).fetch(r -> new Day(r.value1(), r.value2(), r.value3(), r.value4()));
		var search = db.select(calls, count().filterWhere(MCP_CALL.RESULT_COUNT.eq(0))).from(MCP_CALL)
			.where(range.and(MCP_CALL.TOOL_NAME.eq("knowledge_search"))).fetchOne();
		return new Summary(from, to, totals.value1(), totals.value2(), totals.value3(), tools, agents, daily,
			new Search(search.value1(), search.value2()));
	}
}
