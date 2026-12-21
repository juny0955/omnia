package dev.junyoung.omnia.memory.feedback;

import java.util.UUID;

/**
 * @param version 메모리를 적용한 당시의 버전. 이후 수정되었어도 그 버전의 기록으로 남긴다.
 * @param outcome HELPFUL, IRRELEVANT, INCORRECT, OUTDATED, CORRECTED 중 하나
 * @param reason 선택. 비밀값은 가려서 저장한다.
 */
public record FeedbackCommand(UUID memoryId, int version, String outcome, String reason) {
}
