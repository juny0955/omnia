package dev.junyoung.omnia.curation.history;

/** 실행이 쓴 도메인별 지침 버전. version이 null이면 코드 기본 지침을 쓴 것이다. */
public record CurationRunInstruction(String domain, Integer version) {
}
