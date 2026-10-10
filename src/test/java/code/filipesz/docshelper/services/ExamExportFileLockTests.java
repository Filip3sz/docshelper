package code.filipesz.docshelper.services;

import code.filipesz.docshelper.config.GlobalExceptionHandler;
import code.filipesz.docshelper.controllers.KnowledgeBaseController;
import code.filipesz.docshelper.dto.ExamDraftRequest;
import code.filipesz.docshelper.dto.ExamTaskRequest;
import code.filipesz.docshelper.repositories.ChatRepository;
import code.filipesz.docshelper.repositories.KnowledgeBaseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ExamExportFileLockTests {
    private static final String FILE = "material.pdf";
    private static final List<String> FILES = List.of(FILE);
    private static final List<Document> DOCUMENTS = List.of(new Document("Materiał do egzaminu."));

    private final DocumentAssistantService assistant = mock(DocumentAssistantService.class);
    private final KnowledgeBaseRepository sources = mock(KnowledgeBaseRepository.class);
    private final LearnauditorService bridge = mock(LearnauditorService.class);
    private MessageService messages;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        var chats = mock(ChatRepository.class);
        var chatService = new ChatService(chats, transactionManager);
        var knowledgeBase = new KnowledgeBaseService(assistant, mock(VectorStore.class), sources,
                chatService, transactionManager);
        messages = new MessageService(chats, assistant, knowledgeBase, chatService, bridge, transactionManager);
        mvc = MockMvcBuilders.standaloneSetup(new KnowledgeBaseController(knowledgeBase))
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        when(sources.containsAllFiles(FILES)).thenReturn(true);
        when(sources.findChunksByFiles(FILES, 10)).thenReturn(DOCUMENTS);
    }

    @Test
    void blocksDeletingOnlySelectedFilesDuringExportAndReleasesThemOnSuccess() throws Exception {
        var draft = new ExamDraftRequest("Egzamin", "Materiał",
                List.of(new ExamTaskRequest("Pytanie", "Treść", "Kryteria", "Odpowiedź")));
        when(bridge.sendExamDraft(draft)).thenReturn("http://localhost:8080/dashboard/import");
        when(sources.containsAllFiles(FILES)).thenAnswer(invocation -> {
            assertSelectedFileLocked();
            return true;
        });
        when(assistant.generateLearnauditorExam(DOCUMENTS, List.of(), "", 1, "")).thenAnswer(invocation -> {
            assertSelectedFileLocked();
            mvc.perform(delete("/api/knowledge/files").param("fileName", "inny.pdf"))
                    .andExpect(status().isNoContent());
            return draft;
        });

        var result = messages.exportExamToLearnauditor("session-1", "", FILES, 1, "");

        assertEquals("Egzamin", result.title());
        verify(sources).deleteFile("inny.pdf");
        mvc.perform(delete("/api/knowledge/files").param("fileName", FILE))
                .andExpect(status().isNoContent());
        verify(sources).deleteFile(FILE);
    }

    @Test
    void releasesSelectedFilesAfterAnExportError() throws Exception {
        var failure = new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Model zwrócił błąd.");
        when(assistant.generateLearnauditorExam(DOCUMENTS, List.of(), "", 1, "")).thenThrow(failure);

        assertSame(failure, assertThrows(ResponseStatusException.class,
                () -> messages.exportExamToLearnauditor("session-1", "", FILES, 1, "")));

        mvc.perform(delete("/api/knowledge/files").param("fileName", FILE))
                .andExpect(status().isNoContent());
        verify(sources).deleteFile(FILE);
    }

    private void assertSelectedFileLocked() throws Exception {
        mvc.perform(delete("/api/knowledge/files").param("fileName", FILE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Ten plik jest w użyciu. Spróbuj ponownie po zakończeniu bieżącej operacji."));
        verify(sources, never()).deleteFile(FILE);
    }
}
