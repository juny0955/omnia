package dev.junyoung.omnia.memory.feedback;

/** 버전·결과·제출 주체별 피드백 수. 기록된 피드백만 센다. */
public record FeedbackCount(int version, FeedbackOutcome outcome, String submitterType, int count) {
}
