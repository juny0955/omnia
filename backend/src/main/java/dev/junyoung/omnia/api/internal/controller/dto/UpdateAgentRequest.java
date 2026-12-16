package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.List;
import java.util.UUID;

public record UpdateAgentRequest(String name, String description, List<String> permissions, String status, UUID machineId) {
}
