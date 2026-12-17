package dev.junyoung.omnia.curation.internal.service;

public record TuningSnapshot(Boolean decisionEnabled, Double rejectBelow, Double domainThreshold,
	Double projectThreshold, Integer maxConsecutiveFailures, Integer maxChanges) { }
