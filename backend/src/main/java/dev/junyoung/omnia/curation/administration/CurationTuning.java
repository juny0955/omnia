package dev.junyoung.omnia.curation.administration;

public record CurationTuning(SettingValue<Boolean> decisionEnabled, SettingValue<Double> rejectBelow,
	SettingValue<Double> domainThreshold, SettingValue<Double> projectThreshold,
	SettingValue<Integer> maxConsecutiveFailures, SettingValue<Integer> maxChanges) {

	public record SettingValue<T>(T value, String source, T fallbackValue, String fallbackSource) { }
}
