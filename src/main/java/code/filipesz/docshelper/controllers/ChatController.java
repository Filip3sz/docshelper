package code.filipesz.docshelper.controllers;

import code.filipesz.docshelper.services.ChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/chats")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    @PutMapping("/{chatId}/files")
    public ResponseEntity<Void> updateSelectedFiles(
            @PathVariable("chatId") String chatId,
            @RequestBody(required = false) List<String> files) {
        chatService.updateSelectedFiles(chatId, files != null ? files : List.of());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{chatId}")
    public ResponseEntity<Void> deleteChat(@PathVariable("chatId") String chatId) {
        chatService.deleteChat(chatId);
        return ResponseEntity.noContent().build();
    }
}
