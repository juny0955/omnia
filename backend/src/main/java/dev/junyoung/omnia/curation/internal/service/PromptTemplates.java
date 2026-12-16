package dev.junyoung.omnia.curation.internal.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.curation.administration.InstructionDomain;

/** 코드 리소스로 두는 프롬프트. 고정 부분은 고칠 수 없고, 도메인별 지침의 기본값은 DB에 새 버전을 쌓아 덮어쓴다. */
@Component
public class PromptTemplates {

	private static final String FIXED = "curation/prompt/fixed.md";

	private final String fixed = read(FIXED);

	public String defaultInstruction(InstructionDomain domain) {
		return read("curation/prompt/instruction-" + domain.name().toLowerCase() + ".md");
	}

	/** 고정 부분 뒤에 도메인별 지침을 붙여 시스템 프롬프트를 만든다. */
	public String compose(String instruction) {
		return fixed + "\n\n# 지침\n\n" + instruction;
	}

	private static String read(String path) {
		try {
			return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8).strip();
		} catch (IOException e) {
			throw new UncheckedIOException("프롬프트 리소스를 읽을 수 없습니다: " + path, e);
		}
	}
}
