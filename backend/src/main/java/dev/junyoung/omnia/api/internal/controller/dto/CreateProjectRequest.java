package dev.junyoung.omnia.api.internal.controller.dto;

public record CreateProjectRequest(String name, String description, String goal, String repositoryUrl) {
}
