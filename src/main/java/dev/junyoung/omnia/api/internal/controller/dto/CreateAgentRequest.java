package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.List;

/** type을 생략하면 EXTERNAL이다. */
public record CreateAgentRequest(String name, String description, String type, List<String> permissions) {
}
