package code.filipesz.docshelper.services;

import code.filipesz.docshelper.dto.NoteDocument.Page;
import code.filipesz.docshelper.repositories.KnowledgeBaseRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.Media;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.DigestUtils;
import org.springframework.util.MimeTypeUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class KnowledgeBaseService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseService.class);

    private static final String NOTE_SOURCE_PREFIX = "note:";

    private final DocumentAssistantService documentAssistant;
    private final VectorStore vectorStore;
    private final KnowledgeBaseRepository knowledgeBase;
    private final ChatService chatService;
    private final TransactionTemplate transaction;
    private final Set<String> changingFiles = new HashSet<>();

    public KnowledgeBaseService(DocumentAssistantService documentAssistant, VectorStore vectorStore,
                                KnowledgeBaseRepository knowledgeBase, ChatService chatService,
                                PlatformTransactionManager transactionManager) {
        this.documentAssistant = documentAssistant;
        this.vectorStore = vectorStore;
        this.knowledgeBase = knowledgeBase;
        this.chatService = chatService;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public void addFile(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty() || !StringUtils.hasText(file.getOriginalFilename())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Wybierz plik, który nie jest pusty.");
        }
        String fileName = file.getOriginalFilename();
        if (fileName.startsWith(NOTE_SOURCE_PREFIX)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Wybierz inną nazwę pliku.");
        }
        reserveFileChange(fileName);
        try {
            if (knowledgeBase.containsAllFiles(List.of(fileName))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Plik o tej nazwie już istnieje. Usuń go lub zmień nazwę nowego pliku.");
            }
            indexFile(file, fileName);
        } finally {
            releaseFileChange(fileName);
        }
    }

    public Map<String, String> getSources() {
        return knowledgeBase.findSources();
    }

    public void syncNoteSource(UUID noteId, String title, String text, boolean addIfMissing) {
        String source = NOTE_SOURCE_PREFIX + noteId;
        String hash = DigestUtils.md5DigestAsHex(text.getBytes(StandardCharsets.UTF_8));
        boolean reserved = false;
        try {
            synchronized (changingFiles) {
                if (!addIfMissing && !knowledgeBase.containsAllFiles(List.of(source))) return;
                if (knowledgeBase.matchesNoteSource(source, hash)) return;
                reserveFileChange(source);
                reserved = true;
            }
            Document document = new Document(text,
                    Map.of("file_name", source, "note_label", "Notatka · " + title, "note_hash", hash));
            List<Document> chunks = new TokenTextSplitter().apply(List.of(document));
            transaction.executeWithoutResult(status -> {
                knowledgeBase.deleteFile(source);
                vectorStore.add(chunks.isEmpty() ? List.of(document) : chunks);
            });
        } catch (ResponseStatusException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Nie udało się zindeksować notatki {}", noteId, e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Nie udało się zaktualizować bazy wiedzy.");
        } finally {
            if (reserved) releaseFileChange(source);
        }
    }

    public void syncNotebookSource(UUID noteId, String title, String paperColor, List<Page> pages, String strokeSignature) {
        String source = NOTE_SOURCE_PREFIX + noteId;
        String hash = DigestUtils.md5DigestAsHex((title + "|" + strokeSignature).getBytes(StandardCharsets.UTF_8));
        boolean reserved = false;
        try {
            synchronized (changingFiles) {
                if (knowledgeBase.matchesNoteSource(source, hash)) return;
                reserveFileChange(source);
                reserved = true;
            }
            StringBuilder text = new StringBuilder("Zeszyt odręczny [").append(title).append("]:");
            for (int i = 0; i < pages.size(); i++) {
                Page page = pages.get(i);
                if (page.strokes() == null || page.strokes().isEmpty()) continue;
                byte[] png = NotebookPageRenderer.renderPng(page, paperColor);
                Media media = new Media(MimeTypeUtils.IMAGE_PNG, new ByteArrayResource(png));
                String pageDescription;
                try {
                    pageDescription = MathTextNormalizer.normalize(documentAssistant.describeImage(media));
                } catch (RuntimeException e) {
                    log.error("Nie udało się opisać strony {} zeszytu {} przez model AI", i + 1, noteId, e);
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                            "Nie udało się odczytać odręcznego zeszytu przez model AI.");
                }
                if (StringUtils.hasText(pageDescription)) {
                    text.append("\n\nStrona ").append(i + 1).append(":\n").append(pageDescription.strip());
                }
            }
            Document document = new Document(text.toString(),
                    Map.of("file_name", source, "note_label", "Zeszyt · " + title, "note_hash", hash));
            List<Document> chunks = new TokenTextSplitter().apply(List.of(document));
            transaction.executeWithoutResult(status -> {
                knowledgeBase.deleteFile(source);
                vectorStore.add(chunks.isEmpty() ? List.of(document) : chunks);
            });
        } catch (ResponseStatusException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Nie udało się zindeksować zeszytu {}", noteId, e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Nie udało się zaktualizować bazy wiedzy.");
        } finally {
            if (reserved) releaseFileChange(source);
        }
    }

    void deleteNoteSource(UUID noteId) {
        deleteFile(NOTE_SOURCE_PREFIX + noteId);
    }

    public void deleteFile(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Wybierz plik do usunięcia.");
        }
        reserveFileChange(fileName);
        try {
            knowledgeBase.deleteFile(fileName);
        } finally {
            releaseFileChange(fileName);
        }
    }

    void reserveChatWithFiles(List<String> activeFiles, Runnable reserveChatAction) {
        synchronized (changingFiles) {
            if (activeFiles.stream().anyMatch(changingFiles::contains)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Wybrany plik jest w trakcie zmiany. Spróbuj ponownie za chwilę.");
            }
            reserveChatAction.run();
        }
    }

    boolean containsAllFiles(List<String> files) {
        return knowledgeBase.containsAllFiles(files);
    }

    List<Document> fetchDocsForExam(String topic, List<String> files) {
        if (StringUtils.hasText(topic)) {
            return fetchDocs(topic, files);
        }
        return knowledgeBase.findChunksByFiles(files, 10);
    }

    List<Document> fetchDocs(String query, List<String> files) {
        var filters = new FilterExpressionBuilder();
        var selectedFiles = files.stream()
                .map(file -> filters.eq("file_name", file))
                .reduce(filters::or)
                .orElseThrow();
        return vectorStore.similaritySearch(SearchRequest.query(query).withTopK(5)
                .withFilterExpression(selectedFiles.build()));
    }

    private void indexFile(MultipartFile file, String fileName) throws IOException {
        String contentType = file.getContentType();
        if (contentType != null && contentType.startsWith("image/")) {
            processImageFile(file, fileName);
            return;
        }

        var reader = new TikaDocumentReader(new InputStreamResource(file.getInputStream()));
        var docs = reader.read().stream()
                .peek(document -> document.getMetadata().put("file_name", fileName))
                .toList();
        var chunks = new TokenTextSplitter().apply(docs);
        if (chunks.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nie udało się odczytać tekstu z pliku.");
        }
        vectorStore.add(chunks);
    }

    private void processImageFile(MultipartFile file, String fileName) throws IOException {
        var media = ImageScalerService.prepare(file);
        String imageDescription;
        try {
            imageDescription = documentAssistant.describeImage(media);
        } catch (RuntimeException e) {
            log.error("Nie udało się opisać obrazu {} przez model AI", fileName, e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Nie udało się przeanalizować obrazu przez model AI.");
        }

        Document imageDoc = new Document(
                "Zawartość i opis pliku graficznego [" + fileName + "]:\n" + imageDescription,
                Map.of("file_name", fileName)
        );
        vectorStore.add(List.of(imageDoc));
    }

    private void reserveFileChange(String fileName) {
        synchronized (changingFiles) {
            if (changingFiles.contains(fileName)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Trwa zmiana tego pliku. Spróbuj ponownie za chwilę.");
            }
            if (chatService.isFileInUse(fileName)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Ten plik jest w użyciu. Spróbuj ponownie po zakończeniu bieżącej operacji.");
            }
            changingFiles.add(fileName);
        }
    }

    private void releaseFileChange(String fileName) {
        synchronized (changingFiles) {
            changingFiles.remove(fileName);
        }
    }
}
