package dev.junyoung.omnia.curation;

/** Inbox 항목 하나를 처리하며 knowledge에 가하는 변경. 목록의 순서대로 적용된다. */
public sealed interface CurationChange permits CreateChange, UpdateChange, LinkChange {
}
