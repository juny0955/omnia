package dev.junyoung.omnia.memory.feedback;

import java.util.Arrays;

/** 메모리를 적용해 본 결과. 피드백이 없거나 조회만 한 경우는 어느 값도 아니며 성공으로 세지 않는다. */
public enum FeedbackOutcome {
	HELPFUL, IRRELEVANT, INCORRECT, OUTDATED, CORRECTED, NOT_APPLIED;

	/** 메모리 자체의 정확성 문제를 가리키는 결과. 유지보수 신호로 쓴다. */
	public boolean negative() {
		return this == INCORRECT || this == OUTDATED || this == CORRECTED;
	}

	public static FeedbackOutcome parse(String value) {
		return Arrays.stream(values()).filter(o -> o.name().equals(value)).findFirst()
			.orElseThrow(() -> new IllegalArgumentException("알 수 없는 피드백 결과: " + value));
	}
}
