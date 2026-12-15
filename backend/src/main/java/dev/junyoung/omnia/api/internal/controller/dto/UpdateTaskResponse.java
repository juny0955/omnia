package dev.junyoung.omnia.api.internal.controller.dto;

/** changed가 false이면 바뀐 값이 없어 version이 그대로인 것이다. */
public record UpdateTaskResponse(int version, boolean changed) {
}
