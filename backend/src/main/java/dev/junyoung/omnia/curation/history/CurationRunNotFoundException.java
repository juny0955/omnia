package dev.junyoung.omnia.curation.history;

import java.util.UUID;

public class CurationRunNotFoundException extends RuntimeException {

	public CurationRunNotFoundException(UUID runId) {
		super("큐레이션 실행 이력을 찾을 수 없습니다: " + runId);
	}
}
