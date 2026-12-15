package dev.junyoung.omnia.decision;

/** 호출 모듈이 정의하는 판단 기준. id는 이력의 purpose로 남는다. */
public record Policy<D extends Decision>(String id, Question<D> question) {

	public Policy {
		if (id == null || id.isBlank()) {
			throw new IllegalArgumentException("id must not be blank");
		}
		if (question == null) {
			throw new IllegalArgumentException("question must not be null");
		}
	}
}
