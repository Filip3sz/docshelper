package code.filipesz.docshelper.services;

import code.filipesz.docshelper.dto.NoteDocument;
import code.filipesz.docshelper.dto.NoteDocument.DrawingTool;
import code.filipesz.docshelper.dto.NoteDocument.NoteMode;
import code.filipesz.docshelper.dto.NoteDocument.Page;
import code.filipesz.docshelper.dto.NoteDocument.PaperPattern;
import code.filipesz.docshelper.dto.NoteDocument.Point;
import code.filipesz.docshelper.dto.NoteDocument.Stroke;
import code.filipesz.docshelper.dto.NoteSaveRequest;
import code.filipesz.docshelper.entities.Note;
import code.filipesz.docshelper.repositories.NoteRepository;
import code.filipesz.docshelper.repositories.NoteRepository.NoteListItem;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NoteService {
    private static final int MAX_NOTE_BYTES = 2_000_000;

    private final NoteRepository noteRepository;
    private final KnowledgeBaseService knowledgeBaseService;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    public List<NoteListItem> list() {
        return noteRepository.findAllByOrderByUpdatedAtDesc();
    }

    public Note find(UUID id) {
        return noteRepository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Nie znaleziono notatki."));
    }

    public NoteDocument openDocument(Note note) {
        return readDocument(note);
    }

    public String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Nie udało się przygotować danych notatki.", e);
        }
    }

    public Note save(UUID id, NoteSaveRequest request) {
        NoteDocument document = buildDocument(request);
        return persist(id, request.revision(), document);
    }

    public Note importNote(MultipartFile file) {
        String filename = file.getOriginalFilename();
        if (file.isEmpty() || filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".dcs")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Wybierz plik notatki z rozszerzeniem .dcs.");
        }
        if (file.getSize() > MAX_NOTE_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Plik notatki przekracza 2 MB.");
        }
        try (var input = file.getInputStream()) {
            JsonNode root = objectMapper.readTree(input);
            NoteDocument document = parseDocumentNode(root, null);
            return persist(null, null, document);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nie udało się odczytać pliku .dcs.");
        }
    }

    public byte[] exportNote(Note note) {
        try {
            return objectMapper.writeValueAsBytes(readDocument(note));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Nie udało się wyeksportować notatki.", e);
        }
    }

    @Transactional
    public void delete(UUID id) {
        Note note = findForUpdate(id);
        knowledgeBaseService.deleteNoteSource(id);
        noteRepository.delete(note);
    }

    public void syncKnowledgeBase(Note savedNote, boolean addIfMissing) {
        Note note = find(savedNote.getId());
        NoteDocument document = readDocument(note);
        if (document.mode() == NoteMode.NOTEBOOK) {
            if (!addIfMissing) {
                return;
            }
            List<Page> pages = document.pages() != null ? document.pages() : List.of();
            boolean hasStrokes = pages.stream().anyMatch(p -> p.strokes() != null && !p.strokes().isEmpty());
            if (!hasStrokes) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Zapisz lub narysuj coś na kartce, żeby dodać zeszyt do bazy wiedzy.");
            }
            knowledgeBaseService.syncNotebookSource(
                    note.getId(),
                    note.getTitle(),
                    document.paperColor(),
                    pages,
                    toJson(pages)
            );
            return;
        }
        String text = document.text() == null ? "" : document.text().strip();
        if (addIfMissing && text.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dodaj tekst, żeby użyć notatki jako źródła.");
        }
        knowledgeBaseService.syncNoteSource(note.getId(), note.getTitle(),
                text.isBlank() ? note.getTitle() : note.getTitle() + "\n\n" + text, addIfMissing);
    }

    private NoteDocument buildDocument(NoteSaveRequest request) {
        if (request.mode() == NoteMode.TEXT) {
            String text = request.text() == null ? "" : request.text();
            return new NoteDocument(NoteDocument.CURRENT_VERSION, NoteMode.TEXT, request.title(), text, null, null, null);
        }
        PaperPattern pattern = request.pattern() != null ? request.pattern() : PaperPattern.GRID;
        String paperColor = StringUtils.hasText(request.paperColor()) ? request.paperColor() : NoteDocument.DEFAULT_PAPER_COLOR;
        List<Page> pages = (request.pages() == null || request.pages().isEmpty())
                ? List.of(new Page(List.of()))
                : request.pages();
        return new NoteDocument(NoteDocument.CURRENT_VERSION, NoteMode.NOTEBOOK, request.title(), null, pattern, paperColor, pages);
    }

    private Note findForUpdate(UUID id) {
        return noteRepository.findForUpdate(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Nie znaleziono notatki."));
    }

    private Note persist(UUID id, Long revision, NoteDocument document) {
        validate(document);
        Note note = id == null ? new Note() : find(id);
        if (!Objects.equals(note.getRevision(), revision)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Notatka została zmieniona w innej karcie. Otwórz aktualną wersję.");
        }
        try {
            byte[] serialized = objectMapper.writeValueAsBytes(document);
            if (serialized.length > MAX_NOTE_BYTES) {
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Notatka przekracza dopuszczalny rozmiar 2 MB.");
            }
            note.setTitle(document.title().strip());
            note.setMode(document.mode());
            note.setContent(new String(serialized, java.nio.charset.StandardCharsets.UTF_8));
            note.setUpdatedAt(Instant.now());
            return noteRepository.saveAndFlush(note);
        } catch (OptimisticLockingFailureException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Notatka została zmieniona w innej karcie. Otwórz aktualną wersję.");
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Nie udało się zapisać notatki.", e);
        }
    }

    private void validate(NoteDocument document) {
        if (document == null || document.version() != NoteDocument.CURRENT_VERSION || document.mode() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nieobsługiwana wersja formatu notatki.");
        }
        if (!StringUtils.hasText(document.title()) || document.title().strip().length() > 160) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Podaj tytuł notatki o długości od 1 do 160 znaków.");
        }
        if (!validator.validate(document).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Notatka zawiera nieprawidłowe lub zbyt duże dane.");
        }
        if (document.mode() == NoteMode.TEXT) {
            if (document.text() == null || document.pages() != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nieprawidłowa zawartość notatki tekstowej.");
            }
        } else {
            if (document.text() != null || document.pattern() == null
                    || !StringUtils.hasText(document.paperColor())
                    || document.pages() == null || document.pages().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Zeszyt musi zawierać co najmniej jedną stronę.");
            }
        }
    }

    private NoteDocument readDocument(Note note) {
        try {
            JsonNode root = objectMapper.readTree(note.getContent());
            return parseDocumentNode(root, note.getTitle());
        } catch (IOException e) {
            throw new IllegalStateException("Nie udało się odczytać zapisanej notatki.", e);
        }
    }

    private NoteDocument parseDocumentNode(JsonNode root, String fallbackTitle) throws JsonProcessingException {
        if (root == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nie udało się odczytać notatki.");
        }
        if (root.isObject() && root.path("version").asInt() == NoteDocument.CURRENT_VERSION) {
            return objectMapper.readerFor(NoteDocument.class)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readValue(root.toString());
        }
        // Bezpieczna migracja starszych notatek blokowych (v1 / tablica JSON)
        String resolvedTitle = fallbackTitle != null ? fallbackTitle : root.path("title").asText("");
        JsonNode blocksNode = root.isArray() ? root : root.path("blocks");
        if (!blocksNode.isArray()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nieobsługiwana wersja formatu notatki.");
        }
        List<String> textParts = new ArrayList<>();
        List<Page> drawingPages = new ArrayList<>();
        PaperPattern legacyPattern = PaperPattern.GRID;
        for (JsonNode block : blocksNode) {
            String type = block.path("type").asText("");
            if ("DRAWING".equals(type)) {
                String pat = block.path("paper").path("pattern").asText("GRID");
                try {
                    legacyPattern = PaperPattern.valueOf(pat);
                } catch (IllegalArgumentException ignored) {
                }
                int height = Math.max(1, block.path("paper").path("height").asInt(1));
                List<Stroke> strokes = new ArrayList<>();
                for (JsonNode s : block.path("strokes")) {
                    DrawingTool tool = "HIGHLIGHTER".equals(s.path("tool").asText()) ? DrawingTool.HIGHLIGHTER : DrawingTool.PEN;
                    String color = s.path("color").asText("#28231e");
                    BigDecimal width = s.path("width").decimalValue().max(BigDecimal.ONE).min(BigDecimal.valueOf(36));
                    List<Point> points = new ArrayList<>();
                    for (JsonNode pt : s.path("points")) {
                        BigDecimal x = pt.path("x").decimalValue().max(BigDecimal.ZERO).min(BigDecimal.ONE);
                        BigDecimal y = pt.path("y").decimalValue()
                                .divide(BigDecimal.valueOf(height), 4, RoundingMode.HALF_UP)
                                .max(BigDecimal.ZERO).min(BigDecimal.ONE);
                        points.add(new Point(x, y));
                    }
                    if (!points.isEmpty()) {
                        strokes.add(new Stroke(tool, color, width, points));
                    }
                }
                drawingPages.add(new Page(strokes));
            } else {
                String blockText = block.path("text").asText("");
                if (StringUtils.hasText(blockText)) {
                    textParts.add(blockText);
                }
            }
        }
        if (!drawingPages.isEmpty() && textParts.isEmpty()) {
            return new NoteDocument(NoteDocument.CURRENT_VERSION, NoteMode.NOTEBOOK, resolvedTitle, null,
                    legacyPattern, NoteDocument.DEFAULT_PAPER_COLOR, drawingPages);
        }
        return new NoteDocument(NoteDocument.CURRENT_VERSION, NoteMode.TEXT, resolvedTitle,
                String.join("\n\n", textParts), null, null, null);
    }
}
