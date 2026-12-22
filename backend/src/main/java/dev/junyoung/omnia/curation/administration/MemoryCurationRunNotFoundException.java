package dev.junyoung.omnia.curation.administration;

import java.util.UUID;

public class MemoryCurationRunNotFoundException extends RuntimeException {
	public MemoryCurationRunNotFoundException(UUID id) { super("메모리 큐레이션 실행을 찾을 수 없습니다: " + id); }
}
