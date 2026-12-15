package dev.junyoung.omnia.decision.internal.jev;

import dev.junyoung.omnia.decision.Decision;

/** 토큰 수는 응답에 없으면 null이다. */
public record JevResult<D extends Decision>(D decision, String model, Integer inputTokens, Integer outputTokens) {
}
