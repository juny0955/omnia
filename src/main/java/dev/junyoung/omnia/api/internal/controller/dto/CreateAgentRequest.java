package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.List;

public record CreateAgentRequest(String name, String description, List<String> permissions) {
}
