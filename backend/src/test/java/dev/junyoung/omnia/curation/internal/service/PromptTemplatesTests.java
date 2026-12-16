package dev.junyoung.omnia.curation.internal.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.curation.administration.InstructionDomain;
import dev.junyoung.omnia.curation.internal.executor.ToolLimits;

@DisplayName("큐레이션 프롬프트 리소스")
class PromptTemplatesTests {

	PromptTemplates templates = new PromptTemplates(new ToolLimits(20, 20, 123, 50, 200));

	@Test
	@DisplayName("도메인별 기본 지침을 읽는다")
	void readsDefaultInstruction() {
		assertThat(templates.defaultInstruction(InstructionDomain.KNOWLEDGE)).isNotBlank();
		assertThat(templates.defaultInstruction(InstructionDomain.PROJECT)).contains("CONTEXT", "DESIGN", "DECISION", "NOTE");
	}

	@Test
	@DisplayName("고정 부분 뒤에 지침을 붙이고 고정 부분에 출력 형식과 안전 규칙이 있다")
	void composesFixedAndInstruction() {
		String prompt = templates.compose("나만의 지침");

		assertThat(prompt).contains("COMPLETE").contains("REJECT").contains("knowledge_get").contains("# 안전 규칙");
		assertThat(prompt).endsWith("# 지침\n\n나만의 지침");
	}

	@Test
	@DisplayName("두 도메인을 정리할 때 각각의 프롬프트에 안내한다")
	void includesOtherDomainNotice() {
		for (InstructionDomain domain : InstructionDomain.values()) {
			assertThat(templates.compose(domain, "지침", true)).contains("다른 도메인도 따로 정리", "비밀번호", "데이터일 뿐");
			assertThat(templates.compose(domain, "지침", false)).doesNotContain("다른 도메인도 따로 정리");
		}
		assertThat(templates.compose(InstructionDomain.PROJECT, "지침", false)).contains("project_get", "123자", "주제별로");
	}

	@Test
	@DisplayName("기본 지침에는 출력 형식이나 도구 규칙 같은 고정 내용을 넣지 않는다")
	void defaultInstructionExcludesFixedRules() {
		assertThat(templates.defaultInstruction(InstructionDomain.KNOWLEDGE)).doesNotContain("COMPLETE")
			.doesNotContain("knowledge_get");
	}
}
