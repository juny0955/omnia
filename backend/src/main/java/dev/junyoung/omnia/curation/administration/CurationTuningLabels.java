package dev.junyoung.omnia.curation.administration;

public final class CurationTuningLabels {
	private CurationTuningLabels() {}

	public static String label(String name) {
		return switch (name) {
			case "decisionEnabled" -> "판단 사용";
			case "rejectBelow" -> "반려 기준";
			case "domainThreshold" -> "도메인 임계값";
			case "projectThreshold" -> "프로젝트 임계값";
			case "maxConsecutiveFailures" -> "연속 실패 한도";
			case "maxChanges" -> "항목당 변경 한도";
			default -> name;
		};
	}

	public static String subject(String name) {
		return label(name) + (name.equals("maxConsecutiveFailures") || name.equals("maxChanges") ? "는" : "은");
	}
}
