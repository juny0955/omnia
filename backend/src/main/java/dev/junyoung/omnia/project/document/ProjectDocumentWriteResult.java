package dev.junyoung.omnia.project.document;

import java.util.UUID;

public record ProjectDocumentWriteResult(UUID id, int version, boolean changed) {
}
