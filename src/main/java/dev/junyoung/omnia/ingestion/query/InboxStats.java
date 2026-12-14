package dev.junyoung.omnia.ingestion.query;

public record InboxStats(long pending, long processing, long failed) {
}
