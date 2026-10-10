package code.filipesz.docshelper.controllers;

import code.filipesz.docshelper.dto.NoteDocument;
import code.filipesz.docshelper.entities.Note;
import code.filipesz.docshelper.services.NoteService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;
import java.util.UUID;

@Controller
@RequiredArgsConstructor
@RequestMapping("/notes")
public class NotesController {

    private final NoteService noteService;

    @Value("${docshelper.learnauditor-url:http://localhost:8080/dashboard}")
    private String learnauditorUrl = "http://localhost:8080/dashboard";

    @GetMapping
    public String newNote(Model model) {
        return editor(model, null);
    }

    @GetMapping("/{id}")
    public String open(@PathVariable UUID id, Model model) {
        return editor(model, noteService.find(id));
    }

    private String editor(Model model, Note note) {
        model.addAttribute("learnauditorUrl", learnauditorUrl);
        model.addAttribute("notes", noteService.list());
        if (note == null) {
            model.addAttribute("noteMode", "");
            model.addAttribute("title", "");
            model.addAttribute("noteText", "");
            model.addAttribute("notebookPattern", NoteDocument.PaperPattern.GRID.name());
            model.addAttribute("notebookPaperColor", NoteDocument.DEFAULT_PAPER_COLOR);
            model.addAttribute("notebookPagesJson", "[{\"strokes\":[]}]");
            return "notes";
        }
        NoteDocument document = noteService.openDocument(note);
        model.addAttribute("noteId", note.getId());
        model.addAttribute("revision", note.getRevision());
        model.addAttribute("noteMode", document.mode().name());
        model.addAttribute("title", document.title());
        model.addAttribute("noteText", document.text() != null ? document.text() : "");
        model.addAttribute("notebookPattern",
                document.pattern() != null ? document.pattern().name() : NoteDocument.PaperPattern.GRID.name());
        model.addAttribute("notebookPaperColor",
                document.paperColor() != null ? document.paperColor() : NoteDocument.DEFAULT_PAPER_COLOR);
        model.addAttribute("notebookPagesJson",
                noteService.toJson(document.pages() != null ? document.pages() : List.of()));
        return "notes";
    }
}
