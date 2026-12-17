package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import dev.junyoung.omnia.curation.administration.CurationTuningLabels;
import dev.junyoung.omnia.curation.administration.UpdateTuningCommand;

public record UpdateCurationTuningRequest() {
	public static UpdateTuningCommand parse(JsonNode body) {
		if (!body.isObject()) throw new IllegalArgumentException("설정 객체가 필요합니다");
		Map<String, Object> values = new HashMap<>();
		Set<String> clear = new HashSet<>();
		body.properties().forEach(field -> {
			String name = field.getKey();
			JsonNode node = field.getValue();
			switch (name) {
				case "clear" -> {
					if (!node.isArray()) throw new IllegalArgumentException("clear는 문자열 배열이어야 합니다");
					node.forEach(v -> { if (!v.isTextual()) throw new IllegalArgumentException("clear는 문자열 배열이어야 합니다"); clear.add(v.textValue()); });
				}
				case "decisionEnabled" -> { if (!node.isBoolean()) throw new IllegalArgumentException(CurationTuningLabels.subject(name) + " 참 또는 거짓이어야 합니다"); values.put(name, node.booleanValue()); }
				case "rejectBelow", "domainThreshold", "projectThreshold" -> { if (!node.isNumber()) throw new IllegalArgumentException(CurationTuningLabels.subject(name) + " 숫자여야 합니다"); values.put(name, node.doubleValue()); }
				case "maxConsecutiveFailures", "maxChanges" -> { if (!node.isIntegralNumber() || !node.canConvertToInt()) throw new IllegalArgumentException(CurationTuningLabels.subject(name) + " 1~100 사이의 정수여야 합니다"); values.put(name, node.intValue()); }
				default -> throw new IllegalArgumentException("알 수 없는 설정 이름입니다: " + name);
			}
		});
		return new UpdateTuningCommand(values, clear);
	}
}
