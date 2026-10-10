package code.filipesz.docshelper.dto;

import code.filipesz.docshelper.dto.NoteDocument.NoteMode;
import code.filipesz.docshelper.dto.NoteDocument.Page;
import code.filipesz.docshelper.dto.NoteDocument.PaperPattern;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record NoteSaveRequest(
        Long revision,
        @NotNull(message = "Wybierz rodzaj notatki.")
        NoteMode mode,
        @NotNull(message = "Podaj tytuł notatki o długości od 1 do 160 znaków.")
        String title,
        String text,
        PaperPattern pattern,
        String paperColor,
        @Valid List<@NotNull @Valid Page> pages,
        boolean index
) {
}
