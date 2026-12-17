package dev.junyoung.omnia.curation.administration;

import java.util.Map;
import java.util.Set;

public record UpdateTuningCommand(Map<String, Object> values, Set<String> clear) { }
