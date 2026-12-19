package dev.junyoung.omnia.memory.learning;

import java.util.List;

/** 모델에 보여 주는 입력. 모델은 id 대신 이 목록의 ref 번호로만 가리킨다. */
public record LearningInput(List<Experience> experiences, List<Rule> rules) {

	public LearningInput {
		experiences = List.copyOf(experiences);
		rules = List.copyOf(rules);
	}

	public record Experience(int ref, String type, String context, String observation, String feedback) {
	}

	public record Rule(int ref, String title, String content, String scope, String status) {
	}
}
