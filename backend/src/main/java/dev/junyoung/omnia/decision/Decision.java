package dev.junyoung.omnia.decision;

public sealed interface Decision permits BooleanDecision, ChoiceDecision, ScoreDecision {
}
