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
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NoteServiceTests {

    @Mock
    private NoteRepository noteRepository;
    @Mock
    private KnowledgeBaseService knowledgeBaseService;

    private NoteService noteService;

    @BeforeEach
    void setUp() {
        var validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        noteService = new NoteService(noteRepository, knowledgeBaseService, new ObjectMapper(), validator);
    }

    @Test
    void savesAndExportsMultiPageNotebookWithGlobalPattern() {
        UUID id = UUID.randomUUID();
        when(noteRepository.saveAndFlush(any(Note.class))).thenAnswer(inv -> {
            Note n = inv.getArgument(0);
            n.setId(id);
            n.setRevision(0L);
            return n;
        });

        Stroke stroke = new Stroke(
                DrawingTool.PEN,
                "#1d4ed8",
                new BigDecimal("4.5"),
                List.of(new Point(new BigDecimal("0.1"), new BigDecimal("0.2")),
                        new Point(new BigDecimal("0.5"), new BigDecimal("0.6")))
        );
        NoteSaveRequest request = new NoteSaveRequest(
                null,
                NoteMode.NOTEBOOK,
                "Zeszyt z fizyki",
                null,
                PaperPattern.GRID,
                "#fffaf1",
                List.of(new Page(List.of(stroke)), new Page(List.of())),
                false
        );

        Note saved = noteService.save(null, request);
        assertEquals(NoteMode.NOTEBOOK, saved.getMode());
        assertEquals("Zeszyt z fizyki", saved.getTitle());

        NoteDocument reopened = noteService.openDocument(saved);
        assertEquals(NoteMode.NOTEBOOK, reopened.mode());
        assertEquals(PaperPattern.GRID, reopened.pattern());
        assertEquals(2, reopened.pages().size());
        assertEquals(1, reopened.pages().get(0).strokes().size());

        byte[] png = NotebookPageRenderer.renderPng(reopened.pages().get(0), reopened.paperColor());
        assertTrue(png.length > 100);

        when(noteRepository.findById(id)).thenReturn(Optional.of(saved));
        noteService.syncKnowledgeBase(saved, true);
        verify(knowledgeBaseService).syncNotebookSource(
                eq(id), eq("Zeszyt z fizyki"), eq("#fffaf1"), eq(reopened.pages()), any(String.class));

        byte[] exported = noteService.exportNote(saved);
        MockMultipartFile importedFile = new MockMultipartFile("file", "fizyka.dcs", "application/octet-stream", exported);
        Note imported = noteService.importNote(importedFile);
        assertEquals(NoteMode.NOTEBOOK, imported.getMode());
    }

    @Test
    void migratesLegacyBlockJsonAndIndexesTextNote() {
        UUID id = UUID.randomUUID();
        Note legacy = Note.builder()
                .id(id)
                .title("Stara notatka")
                .content("[{\"type\":\"HEADING\",\"text\":\"Wstęp\"},{\"type\":\"TEXT\",\"text\":\"Treść akapitu\"}]")
                .revision(1L)
                .build();

        NoteDocument doc = noteService.openDocument(legacy);
        assertEquals(NoteMode.TEXT, doc.mode());
        assertEquals("Wstęp\n\nTreść akapitu", doc.text());

        when(noteRepository.findById(id)).thenReturn(Optional.of(legacy));
        noteService.syncKnowledgeBase(legacy, true);
        verify(knowledgeBaseService).syncNoteSource(id, "Stara notatka", "Stara notatka\n\nWstęp\n\nTreść akapitu", true);
    }
}
