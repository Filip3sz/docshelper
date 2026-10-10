package code.filipesz.docshelper.entities;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.util.List;
import java.util.UUID;

public final class ActiveReply {

    private final UUID id = UUID.randomUUID();
    private final String chatId;
    private final String question;
    private final List<String> files;
    private final Sinks.One<Void> cancellation = Sinks.one();
    private final Sinks.Many<String> events = Sinks.many().replay().all();
    private volatile boolean cancelled;
    private boolean saved;

    public ActiveReply(String chatId, String question, List<String> files) {
        this.chatId = chatId;
        this.question = question;
        this.files = List.copyOf(files);
    }

    public UUID id() {
        return id;
    }

    public String chatId() {
        return chatId;
    }

    public String question() {
        return question;
    }

    public List<String> files() {
        return files;
    }

    public String title() {
        return Chat.titleFrom(question);
    }

    public Flux<String> stream() {
        return events.asFlux();
    }

    public Mono<Void> cancellationMono() {
        return cancellation.asMono();
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void cancel() {
        this.cancelled = true;
        this.cancellation.tryEmitEmpty();
    }

    public boolean isSaved() {
        return saved;
    }

    public void markSaved() {
        this.saved = true;
    }

    public void emitNext(String chunk) {
        events.tryEmitNext(chunk);
    }

    public void emitError(Throwable error) {
        events.tryEmitError(error);
    }

    public void emitComplete() {
        events.tryEmitComplete();
    }
}
