package dev.junyoung.omnia.memory.internal.service;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.junyoung.omnia.memory.MemoryView;

/** 같은 행동의 규칙 판정: 제목을 소문자·공백 정규화해 같으면 같은 행동이다. 범위는 PROJECT > MACHINE > GLOBAL이 이긴다. */
final class MemoryConflicts {

	private MemoryConflicts() {
	}

	/** 이긴 범위의 규칙만 남기고 입력 순서는 유지한다. 같은 범위의 같은 제목은 충돌이 아니므로 모두 남긴다. */
	static List<MemoryView> resolve(List<MemoryView> rules) {
		Map<String, Integer> best = new HashMap<>();
		for (MemoryView r : rules) {
			best.merge(key(r), rank(r), Math::max);
		}
		return rules.stream().filter(r -> rank(r) == best.get(key(r))).toList();
	}

	private static String key(MemoryView r) {
		return r.title().strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	private static int rank(MemoryView r) {
		return switch (r.scope()) {
			case "PROJECT" -> 2;
			case "MACHINE" -> 1;
			default -> 0;
		};
	}
}
