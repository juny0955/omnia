package dev.junyoung.omnia.memory;

import java.util.List;
import java.util.UUID;

/**
 * 기존 기억에 대한 제안. action은 EDIT(원본 1, 산출물 1, 산출물의 범위로 바꿀 수 있다)과 SUSPEND·RESUME·ARCHIVE(원본 1, 산출물 없음).
 * origin이 ADMIN이면 사용자가 직접 쓴 제안이다.
 */
public record MaintenanceRequest(String action, String origin, String reason, List<SourceRef> sources,
	List<MemoryDraft> outputs, List<UUID> experienceIds) {
}
