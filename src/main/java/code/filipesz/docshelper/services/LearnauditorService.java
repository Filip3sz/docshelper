package code.filipesz.docshelper.services;

import code.filipesz.docshelper.dto.ExamDraftRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

@Service
public class LearnauditorService {

    private static final Logger log = LoggerFactory.getLogger(LearnauditorService.class);

    private static final Availability AVAILABLE = new Availability(true, "");
    private static final Availability UNAVAILABLE = new Availability(false, "LearnAuditor jest niedostępny.");

    private final RestClient restClient;
    private final RestClient statusClient;
    private volatile Availability availability = UNAVAILABLE;

    public LearnauditorService(RestClient.Builder builder,
                               @Value("${docshelper.learnauditor-api-url:http://127.0.0.1:8080}") String apiUrl) {
        this.restClient = client(builder, apiUrl, Duration.ofSeconds(5), Duration.ofSeconds(15));
        this.statusClient = client(builder, apiUrl, Duration.ofSeconds(1), Duration.ofSeconds(2));
    }

    private RestClient client(RestClient.Builder builder, String apiUrl, Duration connectTimeout, Duration readTimeout) {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(connectTimeout);
        requestFactory.setReadTimeout(readTimeout);
        return builder.clone().baseUrl(apiUrl).requestFactory(requestFactory).build();
    }

    public Availability availability() {
        return availability;
    }

    @Scheduled(fixedDelay = 10_000)
    public synchronized void refreshAvailability() {
        try {
            String page = statusClient.get().uri("/").accept(MediaType.TEXT_HTML).retrieve().body(String.class);
            availability = page != null && page.contains("<title>LearnAuditor") ? AVAILABLE : UNAVAILABLE;
        } catch (RestClientException e) {
            availability = UNAVAILABLE;
        }
    }

    public void requireAvailable() {
        refreshAvailability();
        Availability current = availability();
        if (!current.available()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, current.message());
        }
    }

    public String sendExamDraft(ExamDraftRequest draft) {
        try {
            DraftCreatedResponse response = restClient.post()
                    .uri("/api/docshelper/drafts")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(draft)
                    .retrieve()
                    .body(DraftCreatedResponse.class);

            if (response == null || !StringUtils.hasText(response.importUrl())) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "LearnAuditor nie zwrócił linku do utworzenia testu.");
            }
            return response.importUrl();
        } catch (RestClientException e) {
            log.error("Nie udało się przesłać szkicu egzaminu do LearnAuditora", e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Nie udało się przesłać szkicu do LearnAuditora. Sprawdź połączenie i spróbuj ponownie.");
        }
    }

    public record Availability(boolean available, String message) {}

    private record DraftCreatedResponse(String importUrl) {}
}
