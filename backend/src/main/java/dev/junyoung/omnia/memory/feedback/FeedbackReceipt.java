package dev.junyoung.omnia.memory.feedback;

import java.util.UUID;

/**
 * @param duplicate 같은 출처가 같은 버전을 이미 기록했으면 true. 이때 id는 먼저 기록된 것이다.
 * @param lateVersion 제출한 버전이 이미 수정되어 현재 버전보다 낮으면 true
 */
public record FeedbackReceipt(UUID id, UUID memoryId, int version, boolean duplicate, boolean lateVersion) {
}
