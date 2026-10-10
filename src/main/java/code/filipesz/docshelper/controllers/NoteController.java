package code.filipesz.docshelper.controllers;

import code.filipesz.docshelper.dto.NoteDocument.NoteMode;
import code.filipesz.docshelper.dto.NoteSaveRequest;
import code.filipesz.docshelper.entities.Note;
import code.filipesz.docshelper.services.NoteService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/notes")
public class NoteController {

    private final NoteService noteService;

    @PostMapping
    public ResponseEntity<NoteSaveResponse> create(@Valid @RequestBody NoteSaveRequest request) {
        Note note = noteService.save(null, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(toSaveResponse(note, request.index()));
    }

    @PutMapping("/{id}")
    public NoteSaveResponse update(@PathVariable UUID id, @Valid @RequestBody NoteSaveRequest request) {
        Note note = noteService.save(id, request);
        return toSaveResponse(note, request.index());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        noteService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<NoteImportResponse> importNote(@RequestParam("file") MultipartFile file) {
        Note note = noteService.importNote(file);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new NoteImportResponse(note.getId(), noteUrl(note.getId())));
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable UUID id) {
        Note note = noteService.find(id);
        String safeBase = note.getTitle().replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("^-+|-+$", "");
        String filename = (safeBase.isEmpty() ? "notatka" : safeBase) + ".dcs";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(noteService.exportNote(note));
    }

    private NoteSaveResponse toSaveResponse(Note note, boolean index) {
        String warning = syncKnowledgeBase(note, index);
        String okMessage = note.getMode() == NoteMode.NOTEBOOK
                ? (index ? "Zapisano zeszyt i zaktualizowano bazę wiedzy." : "Zapisano zeszyt.")
                : (index ? "Zapisano notatkę i zaktualizowano bazę wiedzy." : "Zapisano notatkę.");
        return new NoteSaveResponse(
                note.getId(),
                note.getRevision(),
                note.getMode(),
                note.getTitle(),
                noteUrl(note.getId()),
                exportUrl(note.getId()),
                warning != null ? warning : okMessage,
                warning != null
        );
    }

    private String syncKnowledgeBase(Note note, boolean addIfMissing) {
        try {
            noteService.syncKnowledgeBase(note, addIfMissing);
            return null;
        } catch (ResponseStatusException e) {
            String prefix = note.getMode() == NoteMode.NOTEBOOK ? "Zeszyt zapisany. " : "Notatka zapisana. ";
            return prefix + e.getReason();
        }
    }

    private String noteUrl(UUID id) {
        return ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/notes/{id}").buildAndExpand(id).getPath();
    }

    private String exportUrl(UUID id) {
        return ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/notes/{id}/export").buildAndExpand(id).getPath();
    }

    public record NoteSaveResponse(UUID id, Long revision, NoteMode mode, String title, String url,
                                   String exportUrl, String message, boolean warning) {}

    public record NoteImportResponse(UUID id, String url) {}
}
