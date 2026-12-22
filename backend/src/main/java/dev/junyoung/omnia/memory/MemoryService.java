package dev.junyoung.omnia.memory;

import java.util.List;
import java.util.UUID;

public interface MemoryService {
	/** 경험을 기록하고 id를 돌려준다. 자격 증명처럼 보이는 값은 가려서 저장한다. */
	UUID observe(ExperienceView experience);

	/** 대상에게 적용되는 ACTIVE 기억만 검색한다. query가 비면 전부 돌려준다. */
	List<MemoryView> search(MemoryAudience audience, String query);

	List<MemoryView> list();

	List<MemoryView> listActive();

	List<ExperienceListItem> experiences();

	List<ExperienceView> evidence(UUID id);

	/** 초안을 검증해 다듬어 돌려준다. 자격 증명이 들었거나 범위가 올바르지 않으면 거부한다. */
	MemoryDraft check(MemoryDraft draft);

	/** 검증을 마친 초안으로 ACTIVE 기억을 version 1로 만든다. 제안 승인에서만 쓴다. */
	MemoryView create(MemoryDraft draft);

	/**
	 * EDIT, SUSPEND, RESUME, ARCHIVE 중 하나를 적용한다. draft는 EDIT에만 쓰며 상태는 그대로 두고 version만 올린다.
	 *
	 * @throws IllegalArgumentException 잘못된 입력, 없는 기억, 허용되지 않는 상태 전이
	 * @throws java.util.ConcurrentModificationException version이 오래된 경우
	 */
	MemoryView change(UUID id, int version, String action, MemoryDraft draft);
}
