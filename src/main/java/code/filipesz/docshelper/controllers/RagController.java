package code.filipesz.docshelper.controllers;

import code.filipesz.docshelper.dto.ExamRequiresRequest;
import code.filipesz.docshelper.services.RagService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequiredArgsConstructor
public class RagController {

    private final RagService ragService;

    @Value("${docshelper.learnauditor-url:http://localhost:8080/dashboard}")
    private String learnauditorUrl = "http://localhost:8080/dashboard";

    @ModelAttribute("learnauditorUrl")
    public String learnauditorUrl() {
        return learnauditorUrl;
    }

    @GetMapping("/")
    public String redirectToRag(@RequestParam(value = "chatId", required = false) String chatId,
                                RedirectAttributes redirect) {
        if (chatId != null && !chatId.isBlank()) {
            redirect.addAttribute("chatId", chatId);
        }
        return "redirect:/rag";
    }

    @GetMapping("/rag")
    public String rag(@RequestParam(value = "chatId", required = false) String chatId, Model model) {
        model.addAllAttributes(ragService.ragData(chatId));
        model.addAttribute("maxExamTasks", ExamRequiresRequest.MAX_TASKS);
        return "rag";
    }

    @GetMapping("/rag/history")
    public String conversationHistory(@RequestParam("chatId") String chatId, Model model) {
        model.addAllAttributes(ragService.conversationHistoryData(chatId));
        return "rag :: history";
    }
}
