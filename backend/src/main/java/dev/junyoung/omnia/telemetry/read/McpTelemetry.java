package dev.junyoung.omnia.telemetry.read;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

public interface McpTelemetry {
	Summary summarize(Instant from, Instant to, ZoneId zone);

	record Summary(Instant from, Instant to, long total, long failed, long denied,
		List<Tool> tools, List<Agent> agents, List<Day> daily, Search search) { }
	record Tool(String tool, long calls, long failed, long denied, double p50Ms, double p95Ms,
		double avgResponseBytes) { }
	record Agent(UUID agentId, long calls, long failed, long denied) { }
	record Day(LocalDate date, long calls, long failed, long denied) { }
	record Search(long calls, long empty) { }
}
