package dev.junyoung.omnia.curation.history;

import java.util.List;

public record CurationRunDetail(CurationRunSummary run, List<CurationRunInstruction> instructions,
	List<CurationRunItemSummary> items) {
}
