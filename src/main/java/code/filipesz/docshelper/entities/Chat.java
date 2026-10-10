package code.filipesz.docshelper.entities;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "chats")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Chat {

    private static final int LEGACY_TITLE_LENGTH = 25;

    @Id
    private String id;

    private String title;

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "chat_selected_files", joinColumns = @JoinColumn(name = "chat_id"))
    @Column(name = "file_name")
    @Builder.Default
    private List<String> selectedFiles = new ArrayList<>();

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "chat_id")
    @OrderBy("id ASC")
    @Builder.Default
    private List<Message> messages = new ArrayList<>();

    public static String titleFrom(String firstMessage) {
        int length = firstMessage.codePointCount(0, firstMessage.length());
        return firstMessage.substring(0, firstMessage.offsetByCodePoints(0, Math.min(length, 255)));
    }

    public String getDisplayTitle() {
        if (title == null || title.length() != LEGACY_TITLE_LENGTH + 3 || !title.endsWith("...") || messages.isEmpty()) {
            return title;
        }

        String firstMessage = messages.getFirst().getText();
        if (firstMessage != null && firstMessage.length() > LEGACY_TITLE_LENGTH
                && title.equals(firstMessage.substring(0, LEGACY_TITLE_LENGTH) + "...")) {
            return titleFrom(firstMessage);
        }
        return title;
    }

    public void addMessage(Message message) {
        messages.add(message);
        message.setChat(this);
    }
}