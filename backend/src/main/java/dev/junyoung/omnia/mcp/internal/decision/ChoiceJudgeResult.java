package dev.junyoung.omnia.mcp.internal.decision;

import java.util.Map;

/** judge_choice 도구의 출력. probabilities는 선택지 이름별 확률이다. */
public record ChoiceJudgeResult(String choice, Map<String, Double> probabilities) {
}
