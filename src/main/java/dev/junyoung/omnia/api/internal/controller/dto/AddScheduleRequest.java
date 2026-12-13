package dev.junyoung.omnia.api.internal.controller.dto;

/** zone을 생략하면 Asia/Seoul, enabled를 생략하면 활성으로 등록한다. */
public record AddScheduleRequest(String cron, String zone, Boolean enabled) {
}
