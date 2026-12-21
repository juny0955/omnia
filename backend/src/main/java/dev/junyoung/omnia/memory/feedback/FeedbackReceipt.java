package dev.junyoung.omnia.memory.feedback;

import java.util.UUID;

/**
 * @param outcome 저장된 결과. duplicate이면 처음 보고한 값이고 다시 보낸 값은 버려진다.
 * @param duplicate 같은 출처가 같은 요청 키를 이미 기록했으면 true. 이때 id는 먼저 기록된 것이다.
 * @param lateVersion 제출한 버전이 이미 수정되어 현재 버전보다 낮으면 true
 */
public record FeedbackReceipt(UUID id, UUID memoryId, int version, String outcome, boolean duplicate,
	boolean lateVersion) {
}
