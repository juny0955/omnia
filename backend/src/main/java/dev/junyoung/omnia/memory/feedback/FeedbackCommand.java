package dev.junyoung.omnia.memory.feedback;

import java.util.UUID;

/**
 * @param version 메모리를 적용한 당시의 버전. 이후 수정되었어도 그 버전의 피드백으로 기록한다.
 * @param reason 한 줄 200자 이하의 짧은 사유. 대화 전문·개인정보·비밀값은 받지 않는다.
 * @param taskId 같은 작업의 재전송을 걸러 내는 기준. 없으면 requestId, 그것도 없으면 결과와 사유가 기준이다.
 */
public record FeedbackCommand(UUID memoryId, int version, FeedbackOutcome outcome, String reason, UUID taskId,
	String requestId) {
}
