package dev.junyoung.omnia.api.internal.controller;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.agent.directory.AgentProfile;
import dev.junyoung.omnia.telemetry.read.McpTelemetry;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
class TelemetryAdminController {
	private final McpTelemetry telemetry;
	private final AgentDirectory agents;

	@GetMapping("/api/admin/telemetry/mcp")
	Response get(@RequestParam(required = false) String from, @RequestParam(required = false) String to,
		@RequestParam(defaultValue = "UTC") String zone) {
		try {
			Instant end = to == null ? Instant.now() : Instant.parse(to);
			Instant start = from == null ? end.minus(Duration.ofDays(7)) : Instant.parse(from);
			if (!ZoneId.getAvailableZoneIds().contains(zone)) {
				throw new IllegalArgumentException("시간대가 올바르지 않습니다");
			}
			ZoneId zoneId = ZoneId.of(zone);
			if (!start.isBefore(end) || Duration.between(start, end).compareTo(Duration.ofDays(90)) > 0) {
				throw new IllegalArgumentException("조회 기간은 90일 이하여야 합니다");
			}
			var summary = telemetry.summarize(start, end, zoneId);
			List<Agent> agentRows = summary.agents().stream().map(a -> new Agent(a.agentId(),
				a.agentId() == null ? null : agents.find(a.agentId()).map(AgentProfile::name).orElse(null),
				a.calls(), a.failed(), a.denied())).toList();
			return new Response(summary.from(), summary.to(), summary.total(), summary.failed(), summary.denied(),
				summary.tools(), agentRows, summary.daily(), summary.search());
		} catch (DateTimeException e) {
			throw new IllegalArgumentException("시각 또는 시간대가 올바르지 않습니다", e);
		}
	}

	record Agent(UUID agentId, String agentName, long calls, long failed, long denied) { }
	record Response(Instant from, Instant to, long total, long failed, long denied, List<McpTelemetry.Tool> tools,
		List<Agent> agents, List<McpTelemetry.Day> daily, McpTelemetry.Search search) { }
}
