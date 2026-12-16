package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.curation.history.CurationRunDetail;
import dev.junyoung.omnia.curation.history.CurationRunInstruction;
import dev.junyoung.omnia.curation.history.CurationRunItemSummary;

public record CurationRunDetailResponse(CurationRunResponse run, List<Instruction> instructions, List<Item> items) {

	/** version이 null이면 기본 지침을 쓴 것이다. */
	public record Instruction(String domain, Integer version) {

		static Instruction from(CurationRunInstruction i) {
			return new Instruction(i.domain(), i.version());
		}
	}

	public record Item(UUID id, UUID inboxId, String outcome, String result, String errorMessage,
		OffsetDateTime startedAt, OffsetDateTime finishedAt, Integer inputTokens, Integer outputTokens) {

		static Item from(CurationRunItemSummary i) {
			return new Item(i.id(), i.inboxId(), i.outcome(), i.result(), i.errorMessage(), i.startedAt(),
				i.finishedAt(), i.inputTokens(), i.outputTokens());
		}
	}

	public static CurationRunDetailResponse from(CurationRunDetail d) {
		return new CurationRunDetailResponse(CurationRunResponse.from(d.run()),
			d.instructions().stream().map(Instruction::from).toList(), d.items().stream().map(Item::from).toList());
	}
}
