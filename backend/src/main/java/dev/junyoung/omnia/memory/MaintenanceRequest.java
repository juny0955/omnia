package dev.junyoung.omnia.memory;

import java.util.List;
import java.util.UUID;

/**
 * 기억 유지보수 제안. action은 EDIT·SCOPE(원본 1, 산출물 1), MERGE(원본 2+, 산출물 1), SPLIT(원본 1, 산출물 2+),
 * SUSPEND·ARCHIVE(원본 1+, 산출물 없음). origin은 ADMIN 또는 ANALYZER. 원본은 모두 같은 범위여야 한다.
 */
public record MaintenanceRequest(String action, String origin, String reason, List<SourceRef> sources,
	List<MemoryDraft> outputs, List<UUID> experienceIds) {
}
