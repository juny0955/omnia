package dev.junyoung.omnia.api.internal.controller.dto;

public record UpdateProviderRequest(String name, String baseUrl, Boolean enabled) {
}
