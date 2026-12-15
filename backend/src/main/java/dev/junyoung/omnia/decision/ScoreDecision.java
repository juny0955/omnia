package dev.junyoung.omnia.decision;

/** score는 단계 번호의 확률 가중 평균이라 정수가 아닐 수 있다. */
public record ScoreDecision(double score) implements Decision {
}
