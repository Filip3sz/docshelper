package code.filipesz.docshelper.services;

import code.filipesz.docshelper.config.GlobalExceptionHandler;
import code.filipesz.docshelper.controllers.MessageController;
import code.filipesz.docshelper.repositories.ChatRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LearnauditorServiceTests {

    @Test
    void exposesCachedAvailabilityAndRecoversAfterLearnauditorStarts() throws Exception {
        var page = new AtomicReference<String>();
        var requests = new AtomicInteger();
        var client = RestClient.builder().requestInterceptor((request, body, execution) -> {
            assertEquals(HttpMethod.GET, request.getMethod());
            assertEquals("/", request.getURI().getPath());
            requests.incrementAndGet();
            String html = page.get();
            if (html == null) throw new ConnectException("Connection refused");
            var response = new MockClientHttpResponse(html.getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
            response.getHeaders().setContentType(MediaType.TEXT_HTML);
            return response;
        });
        var service = new LearnauditorService(client, "http://localhost:8080");
        var mvc = MockMvcBuilders.standaloneSetup(new MessageController(mock(MessageService.class), service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        service.refreshAvailability();
        mvc.perform(get("/api/messages/learnauditor-status"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.message").value("LearnAuditor jest niedostępny."));
        assertEquals(1, requests.get());

        page.set("<title>LearnAuditor - Exam</title>");
        service.refreshAvailability();
        mvc.perform(get("/api/messages/learnauditor-status"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(true));
        assertEquals(2, requests.get());

        page.set("<title>Inna aplikacja</title>");
        service.refreshAvailability();
        assertFalse(service.availability().available());
    }

    @Test
    void refusesExamBeforeItFetchesDocumentsOrCallsAiWhenLearnauditorIsDown() {
        var client = RestClient.builder().requestInterceptor((request, body, execution) -> {
            throw new ConnectException("Connection refused");
        });
        var bridge = new LearnauditorService(client, "http://localhost:8080");
        var chats = mock(ChatRepository.class);
        var assistant = mock(DocumentAssistantService.class);
        var knowledgeBase = mock(KnowledgeBaseService.class);
        var chatService = mock(ChatService.class);
        var messages = new MessageService(chats, assistant, knowledgeBase, chatService, bridge, mock(PlatformTransactionManager.class));
        var files = List.of("notatki.pdf");
        when(knowledgeBase.containsAllFiles(files)).thenReturn(true);

        var error = assertThrows(ResponseStatusException.class,
                () -> messages.exportExamToLearnauditor("session-1", "", files, 3, ""));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        assertEquals("LearnAuditor jest niedostępny.", error.getReason());
        verifyNoInteractions(chats, assistant);
        verify(knowledgeBase, never()).fetchDocsForExam(anyString(), anyList());
        verify(chatService).releaseChat(eq("session-1"), any());
    }
}
