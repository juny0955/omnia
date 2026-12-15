package dev.junyoung.omnia.mcp.internal.decision;

/** judge_score 도구의 출력. score는 0부터 시작하는 단계 번호의 확률 가중 평균이라 정수가 아닐 수 있다. */
public record ScoreJudgeResult(double score) {
}
