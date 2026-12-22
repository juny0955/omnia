package dev.junyoung.omnia.memory;

import java.util.List;

public record ProposalDetail(ProposalView proposal, List<MemoryDraft> outputs, List<SourceRef> sources,
	List<ProposalEvent> history, String beforeScope, String beforeScopeKey) {
}
