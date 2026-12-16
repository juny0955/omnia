package dev.junyoung.omnia.curation;

import dev.junyoung.omnia.project.document.CreateProjectDocumentCommand;

public record ProjectCreateChange(CreateProjectDocumentCommand command) implements CurationChange {
}
