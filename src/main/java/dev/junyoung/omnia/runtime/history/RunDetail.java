package dev.junyoung.omnia.runtime.history;

import java.util.List;

public record RunDetail(RunSummary run, List<RunItemSummary> items) {
}
