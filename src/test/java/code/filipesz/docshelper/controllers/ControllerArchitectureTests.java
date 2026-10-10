package code.filipesz.docshelper.controllers;

import code.filipesz.docshelper.config.GlobalExceptionHandler;
import code.filipesz.docshelper.dto.NoteDocument;
import code.filipesz.docshelper.dto.NoteDocument.NoteMode;
import code.filipesz.docshelper.dto.NoteDocument.Page;
import code.filipesz.docshelper.dto.NoteDocument.PaperPattern;
import code.filipesz.docshelper.dto.NoteSaveRequest;
import code.filipesz.docshelper.entities.Chat;
import code.filipesz.docshelper.entities.Note;
import code.filipesz.docshelper.repositories.NoteRepository.NoteListItem;
import code.filipesz.docshelper.services.ChatService;
import code.filipesz.docshelper.services.KnowledgeBaseService;
import code.filipesz.docshelper.services.NoteService;
import code.filipesz.docshelper.services.RagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.server.ResponseStatusException;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@ExtendWith(MockitoExtension.class)
class ControllerArchitectureTests {

    @Mock
    private RagService ragService;
    @Mock
    private ChatService chatService;
    @Mock
    private KnowledgeBaseService knowledgeBaseService;
    @Mock
    private NoteService noteService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setCharacterEncoding("UTF-8");
        var engine = new SpringTemplateEngine();
        engine.setTemplateResolver(templates);
        var views = new ThymeleafViewResolver();
        views.setTemplateEngine(engine);
        views.setCharacterEncoding("UTF-8");

        var validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mvc = MockMvcBuilders.standaloneSetup(
                        new RagController(ragService),
                        new NotesController(noteService),
                        new ChatController(chatService),
                        new KnowledgeBaseController(knowledgeBaseService),
                        new NoteController(noteService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setViewResolvers(views)
                .build();
        views.setApplicationContext(mvc.getDispatcherServlet().getWebApplicationContext());
    }

    @Test
    void ragControllerRendersStandaloneViewWithConfirmDialog() throws Exception {
        Chat sampleChat = Chat.builder().id("session-1").title("Analiza umowy").build();
        when(ragService.ragData("session-1")).thenReturn(Map.of(
                "currentChatId", "session-1",
                "chats", List.of(sampleChat),
                "conversationTitle", "Analiza umowy",
                "sources", Map.of("umowa.pdf", "umowa.pdf"),
                "messages", List.of(),
                "selectedContextFiles", List.of("umowa.pdf"),
                "activeReplyId", "",
                "activeQuestion", ""
        ));

        mvc.perform(get("/").param("chatId", "session-1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/rag?chatId=session-1"));

        mvc.perform(get("/rag").param("chatId", "session-1"))
                .andExpect(status().isOk())
                .andExpect(view().name("rag"))
                .andExpect(content().string(containsString("id=\"confirm-dialog\"")))
                .andExpect(content().string(containsString("data-delete-chat=\"session-1\"")))
                .andExpect(content().string(containsString("data-delete-file=\"umowa.pdf\"")));
    }

    @Test
    void notesControllerRendersChooserAndNotebookEditorViews() throws Exception {
        UUID noteId = UUID.randomUUID();
        Note note = Note.builder()
                .id(noteId)
                .revision(2L)
                .mode(NoteMode.NOTEBOOK)
                .title("Schemat wektorów")
                .content("{}")
                .build();
        NoteDocument doc = new NoteDocument(
                NoteDocument.CURRENT_VERSION,
                NoteMode.NOTEBOOK,
                "Schemat wektorów",
                null,
                PaperPattern.GRID,
                NoteDocument.DEFAULT_PAPER_COLOR,
                List.of(new Page(List.of()))
        );

        NoteListItem item = new NoteListItem() {
            @Override
            public UUID getId() { return noteId; }
            @Override
            public String getTitle() { return "Schemat wektorów"; }
            @Override
            public NoteMode getMode() { return NoteMode.NOTEBOOK; }
        };
        when(noteService.list()).thenReturn(List.of(item));

        mvc.perform(get("/notes"))
                .andExpect(status().isOk())
                .andExpect(view().name("notes"))
                .andExpect(content().string(containsString("data-choose-mode=\"TEXT\"")))
                .andExpect(content().string(containsString("data-choose-mode=\"NOTEBOOK\"")));

        when(noteService.find(noteId)).thenReturn(note);
        when(noteService.openDocument(note)).thenReturn(doc);
        when(noteService.toJson(any())).thenReturn("[{\"strokes\":[]}]");

        mvc.perform(get("/notes/{id}", noteId))
                .andExpect(status().isOk())
                .andExpect(view().name("notes"))
                .andExpect(content().string(containsString("id=\"confirm-dialog\"")))
                .andExpect(content().string(containsString("data-delete-note=\"" + noteId + "\"")))
                .andExpect(content().string(containsString("/api/notes/" + noteId + "/export")));
    }

    @Test
    void chatAndKnowledgeRestEndpointsHandleMutations() throws Exception {
        mvc.perform(put("/api/chats/{chatId}/files", "session-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[\"a.pdf\",\"b.pdf\"]"))
                .andExpect(status().isNoContent());
        verify(chatService).updateSelectedFiles("session-1", List.of("a.pdf", "b.pdf"));

        mvc.perform(delete("/api/chats/{chatId}", "session-1"))
                .andExpect(status().isNoContent());
        verify(chatService).deleteChat("session-1");

        MockMultipartFile file = new MockMultipartFile("file", "notatki.pdf", "application/pdf", "treść".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/knowledge/files").file(file))
                .andExpect(status().isCreated());
        verify(knowledgeBaseService).addFile(file);

        mvc.perform(delete("/api/knowledge/files").param("fileName", "notatki.pdf"))
                .andExpect(status().isNoContent());
        verify(knowledgeBaseService).deleteFile("notatki.pdf");
    }

    @Test
    void noteRestControllerHandlesTextAndNotebookCrud() throws Exception {
        UUID noteId = UUID.randomUUID();
        Note saved = Note.builder()
                .id(noteId)
                .revision(0L)
                .mode(NoteMode.TEXT)
                .title("Nowa notatka")
                .content("{}")
                .build();

        when(noteService.save(eq(null), any(NoteSaveRequest.class))).thenReturn(saved);

        mvc.perform(post("/api/notes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":null,\"mode\":\"TEXT\",\"title\":\"Nowa notatka\",\"text\":\"Treść wykładu\",\"index\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(noteId.toString()))
                .andExpect(jsonPath("$.mode").value("TEXT"))
                .andExpect(jsonPath("$.url").value("/notes/" + noteId))
                .andExpect(jsonPath("$.exportUrl").value("/api/notes/" + noteId + "/export"))
                .andExpect(jsonPath("$.warning").value(false))
                .andExpect(jsonPath("$.message").value("Zapisano notatkę i zaktualizowano bazę wiedzy."));
        verify(noteService).syncKnowledgeBase(eq(saved), eq(true));

        saved.setRevision(1L);
        when(noteService.save(eq(noteId), any(NoteSaveRequest.class))).thenReturn(saved);
        doThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dodaj tekst, żeby użyć notatki jako źródła."))
                .when(noteService).syncKnowledgeBase(saved, true);

        mvc.perform(put("/api/notes/{id}", noteId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":0,\"mode\":\"TEXT\",\"title\":\"Zmieniona\",\"text\":\"\",\"index\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warning").value(true))
                .andExpect(jsonPath("$.message").value("Notatka zapisana. Dodaj tekst, żeby użyć notatki jako źródła."));

        MockMultipartFile dcs = new MockMultipartFile("file", "test.dcs", "application/octet-stream", "{}".getBytes(StandardCharsets.UTF_8));
        when(noteService.importNote(dcs)).thenReturn(saved);
        mvc.perform(multipart("/api/notes/import").file(dcs))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value("/notes/" + noteId));

        when(noteService.find(noteId)).thenReturn(saved);
        when(noteService.exportNote(saved)).thenReturn("{\"version\":2}".getBytes(StandardCharsets.UTF_8));
        mvc.perform(get("/api/notes/{id}/export", noteId))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString(".dcs")));

        mvc.perform(delete("/api/notes/{id}", noteId))
                .andExpect(status().isNoContent());
        verify(noteService).delete(noteId);
    }
}
