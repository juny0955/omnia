package dev.junyoung.omnia.decision;

/** D는 이 질문이 돌려받는 답의 타입이다. */
public sealed interface Question<D extends Decision> permits BooleanQuestion, ChoiceQuestion, ScoreQuestion {

	String instructions();
}
