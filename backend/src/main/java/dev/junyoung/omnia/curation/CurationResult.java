package dev.junyoung.omnia.curation;

import java.util.List;

/** 변경마다 실제로 일어난 일. 요청한 변경과 같은 순서이다. */
public record CurationResult(List<AppliedChange> applied) {

	public CurationResult {
		applied = List.copyOf(applied);
	}
}
