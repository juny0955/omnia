package dev.junyoung.omnia.runtime.history;

import java.util.UUID;

public class RunNotFoundException extends RuntimeException {

	public RunNotFoundException(UUID runId) {
		super("실행 이력을 찾을 수 없습니다: " + runId);
	}
}
