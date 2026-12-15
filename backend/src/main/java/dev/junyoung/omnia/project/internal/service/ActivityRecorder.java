package dev.junyoung.omnia.project.internal.service;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import dev.junyoung.omnia.project.internal.model.ActivityEntry;
import dev.junyoung.omnia.project.internal.model.ActivitySubject;
import dev.junyoung.omnia.project.internal.repository.ActivityRepository;
import lombok.RequiredArgsConstructor;

/** 쓰기 서비스가 변경과 같은 트랜잭션에서 호출한다. 기록이 실패하면 변경도 롤백한다. */
@Component
@RequiredArgsConstructor
public class ActivityRecorder {

	private final ActivityRepository activities;

	public void record(UUID projectId, ActivitySubject subjectType, UUID subjectId,
		String action, UUID agentId, Map<String, Object> payload) {
		activities.insert(new ActivityEntry(projectId, subjectType, subjectId, action, agentId, payload));
	}
}
