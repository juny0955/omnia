package dev.junyoung.omnia.curation.internal.service;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import dev.junyoung.omnia.curation.internal.maintenance.ChatMaintenanceLlm;
import dev.junyoung.omnia.memory.MaintenanceRequest;
import dev.junyoung.omnia.memory.MaintenanceService;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.SourceRef;
import dev.junyoung.omnia.memory.ProposalService;
import dev.junyoung.omnia.memory.feedback.MemoryFeedback;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class MemoryMaintenanceStep {
	private static final Set<String> NEGATIVE = Set.of("INCORRECT", "OUTDATED", "CORRECTED");
	private final MemoryService memories;
	private final MemoryFeedback feedback;
	private final ProposalService proposals;
	private final MaintenanceService maintenance;
	private final ChatMaintenanceLlm llm;
	private final JdbcClient jdbc;
	private final TransactionTemplate tx;

	/** @param analyzed 모델에 판단을 맡긴 규칙 수 @param proposed 그중 제안을 만든 수 */
	public record Result(int analyzed, int proposed) {}

	public Result run(UUID modelId, Duration timeout) throws Exception {
		long deadline = System.nanoTime() + timeout.toNanos();
		Set<UUID> pending = proposals.pending().stream().map(p -> p.memoryId()).filter(Objects::nonNull).collect(Collectors.toSet());
		int analyzed = 0;
		int created = 0;
		for (var memory : memories.listActive()) {
			if (!memory.status().equals("ACTIVE") || pending.contains(memory.id())) continue;
			var reports = feedback.list(memory.id()).stream().filter(f -> f.version() == memory.version()).toList();
			if (reports.stream().noneMatch(f -> NEGATIVE.contains(f.outcome()))) continue;
			String key = memory.version() + ":" + reports.stream().map(f -> f.id().toString()).sorted().collect(Collectors.joining(","));
			String previous = jdbc.sql("SELECT evidence_key FROM curation.memory_analysis WHERE target_type = 'MEMORY' AND target_id = ?")
				.param(memory.id()).query(String.class).optional().orElse(null);
			if (key.equals(previous)) continue;
			long remaining = deadline - System.nanoTime();
			if (remaining <= 0) throw new IllegalStateException("기억 유지보수 제한 시간을 넘었다");
			String input = "규칙: " + memory.title() + "\n" + memory.content() + "\n피드백:\n" + reports.stream()
				.map(f -> f.outcome() + ": " + Objects.toString(f.reason(), ""))
				.collect(Collectors.joining("\n"));
			analyzed++;
			var decision = llm.decide(modelId, Duration.ofNanos(remaining), input);
			if (decision == null || decision.action() == null || !Set.of("NONE", "EDIT", "SUSPEND", "ARCHIVE").contains(decision.action()))
				throw new IllegalArgumentException("잘못된 유지보수 판단");
			if (!decision.action().equals("NONE") && (decision.reason() == null || decision.reason().isBlank()))
				throw new IllegalArgumentException("유지보수 제안 사유가 필요하다");
			if (decision.reason() != null && decision.reason().length() > 1000)
				throw new IllegalArgumentException("유지보수 제안 사유가 너무 길다");
			boolean proposed = tx.execute(status -> {
				if (!decision.action().equals("NONE")) {
					var outputs = decision.action().equals("EDIT")
						? List.of(new MemoryDraft(decision.title(), decision.content(), memory.scope(), memory.scopeKey())) : List.<MemoryDraft>of();
					maintenance.create(new MaintenanceRequest(decision.action(), "ANALYZER", decision.reason(),
						List.of(new SourceRef(memory.id(), memory.version())), outputs, List.of()));
				}
				jdbc.sql("""
					INSERT INTO curation.memory_analysis (target_type, target_id, evidence_key) VALUES ('MEMORY', :id, :key)
					ON CONFLICT (target_type, target_id) DO UPDATE SET evidence_key = EXCLUDED.evidence_key, analyzed_at = now()
					""").param("id", memory.id()).param("key", key).update();
				return !decision.action().equals("NONE");
			});
			if (proposed) created++;
		}
		return new Result(analyzed, created);
	}
}
