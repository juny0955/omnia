package dev.junyoung.omnia.decision;

/** 호출 모듈이 정의하는 판단 기준. 질문을 바꾸면 version을 올린다. */
public record Policy<D extends Decision>(String id, int version, Question<D> question) {

	public Policy {
		if (id == null || id.isBlank()) {
			throw new IllegalArgumentException("id must not be blank");
		}
		if (version < 1) {
			throw new IllegalArgumentException("version must be positive");
		}
		if (question == null) {
			throw new IllegalArgumentException("question must not be null");
		}
	}
}
