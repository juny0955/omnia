package dev.junyoung.omnia.curation;

import dev.junyoung.omnia.project.document.UpdateProjectDocumentCommand;

public record ProjectUpdateChange(UpdateProjectDocumentCommand command) implements CurationChange {
}
