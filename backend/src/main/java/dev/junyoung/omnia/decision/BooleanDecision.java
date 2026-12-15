package dev.junyoung.omnia.decision;

/** probability는 참일 확률(0~1)이다. */
public record BooleanDecision(double probability) implements Decision {
}
