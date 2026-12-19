package dev.junyoung.omnia.memory;

import java.util.List;
import java.util.UUID;

public interface MemoryService {
	/** 경험을 기록하고 id를 돌려준다. 자격 증명처럼 보이는 값은 가려서 저장한다. */
	UUID observe(ExperienceView experience);

	/** 대상에게 적용되는 ACTIVE 기억만 검색한다. query가 비면 전부 돌려준다. */
	List<MemoryView> search(MemoryAudience audience, String query);

	List<MemoryView> list();

	List<ExperienceListItem> experiences();

	List<ExperienceView> evidence(UUID id);

	/** 근거 경험을 달아 CANDIDATE 기억을 만든다. 자격 증명이 든 초안은 거부한다. */
	MemoryView propose(MemoryDraft draft, List<UUID> experienceIds);

	/**
	 * APPROVE, REJECT, SUSPEND, RESUME, ARCHIVE, EDIT 중 하나를 적용한다. draft는 EDIT에만 쓰며 EDIT은 다시 CANDIDATE가 된다.
	 *
	 * @throws IllegalArgumentException 잘못된 입력, 없는 기억, 허용되지 않는 상태 전이
	 * @throws java.util.ConcurrentModificationException version이 오래된 경우
	 */
	MemoryView change(UUID id, int version, String action, MemoryDraft draft);
}
