package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.List;

public record UpdateAgentRequest(String name, String description, List<String> permissions, String status) {
}
