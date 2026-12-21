package com.acme.tickit.tickitbackend.troubleshooting;

import com.acme.tickit.tickitbackend.iam.domain.model.aggregates.Company;
import com.acme.tickit.tickitbackend.iam.domain.model.aggregates.User;
import com.acme.tickit.tickitbackend.iam.domain.model.valueobjects.Roles;
import com.acme.tickit.tickitbackend.iam.infrastructure.persistence.jpa.repositories.CompanyRepository;
import com.acme.tickit.tickitbackend.iam.infrastructure.persistence.jpa.repositories.RoleRepository;
import com.acme.tickit.tickitbackend.iam.infrastructure.persistence.jpa.repositories.UserRepository;
import com.acme.tickit.tickitbackend.iam.infrastructure.tokens.jwt.services.TokenServiceImpl;
import com.acme.tickit.tickitbackend.shared.domain.model.valueobjects.Language;
import com.acme.tickit.tickitbackend.troubleshooting.application.internal.eventhandlers.IssueReportCreatedForCoincidenceEventHandler;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.aggregates.IssueReport;
import com.acme.tickit.tickitbackend.troubleshooting.infrastructure.persistence.jpa.repositories.IssueCoincidenceRepository;
import com.acme.tickit.tickitbackend.troubleshooting.infrastructure.persistence.jpa.repositories.IssueReportRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "tickit.duplicates.enabled=true",
        "tickit.duplicates.cloudflare-account-id=00000000000000000000000000000000",
        "tickit.duplicates.cloudflare-api-token=test-only-workers-ai-token",
        "spring.jpa.open-in-view=false",
        "authorization.jwt.secret=test-only-duplicate-suggestions-jwt-signing-secret"
})
@EnabledIfEnvironmentVariable(named = "TICKIT_TEST_DB_URL", matches = ".+")
class IssueDuplicateSuggestionTests {
    private static final AtomicReference<String> lastModelRequest = new AtomicReference<>();
    private static final AtomicReference<String> modelResponse = new AtomicReference<>();
    private static final AtomicInteger modelCalls = new AtomicInteger();
    private static final AtomicReference<HttpStatus> modelStatus = new AtomicReference<>(HttpStatus.OK);

    @DynamicPropertySource
    static void testServices(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("TICKIT_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("TICKIT_TEST_DB_USERNAME"));
        registry.add("spring.datasource.password", () -> System.getenv("TICKIT_TEST_DB_PASSWORD"));
    }

    @TestConfiguration
    static class WorkersAiStub {
        @Bean
        @Primary
        RestClient.Builder workersAiTestBuilder() {
            return RestClient.builder().requestInterceptor((request, body, execution) -> {
                assertThat(request.getURI().toString()).isEqualTo(
                        "https://api.cloudflare.com/client/v4/accounts/00000000000000000000000000000000/ai/v1/chat/completions");
                assertThat(request.getHeaders().getFirst("Authorization")).isEqualTo("Bearer test-only-workers-ai-token");
                modelCalls.incrementAndGet();
                lastModelRequest.set(new String(body, StandardCharsets.UTF_8));
                var response = new MockClientHttpResponse(modelResponse.get().getBytes(StandardCharsets.UTF_8),
                        modelStatus.get());
                response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                return response;
            });
        }
    }

    @Autowired private CompanyRepository companies;
    @Autowired private UserRepository users;
    @Autowired private RoleRepository roles;
    @Autowired private IssueReportRepository reports;
    @Autowired private IssueCoincidenceRepository legacyCoincidences;
    @Autowired private TokenServiceImpl tokens;
    @Autowired private ObjectMapper mapper;
    @Autowired private ApplicationContext context;
    @LocalServerPort private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void supportCanReviewOnlyItsCompanySuggestionsWithoutChangingTickets() throws Exception {
        var company = companies.save(new Company("Empresa A", null, null, false, false, "Empresa A"));
        var otherCompany = companies.save(new Company("Empresa B", null, null, false, false, "Empresa B"));
        var support = user(company, Roles.IT_MEMBER);
        var employee = user(company, Roles.EMPLOYEE);
        var otherSupport = user(otherCompany, Roles.IT_HEAD);
        var source = report(support, "Pantalla vacía al pagar", "La aplicación queda en blanco después de pagar con tarjeta.", "ES");
        var candidate = report(support, "Blank checkout", "The checkout page goes white after submitting a card payment.", "EN");
        var otherTicket = report(otherSupport, "Ticket privado", "Contenido privado de otra empresa, excluded from the model.", "ES");
        var coincidenceCount = legacyCoincidences.count();
        assertThat(context.getBeansOfType(IssueReportCreatedForCoincidenceEventHandler.class)).isEmpty();

        assertThat(request("POST", source.getId(), "/scan", employee, null).statusCode()).isEqualTo(403);
        assertThat(request("POST", otherTicket.getId(), "/scan", support, null).statusCode()).isEqualTo(404);
        assertThat(modelCalls.get()).isZero();

        replyWithMatch(1);
        var scan = request("POST", source.getId(), "/scan", support, null);
        assertThat(scan.statusCode()).as("scan response: %s", scan.body()).isEqualTo(200);
        var rows = mapper.readTree(scan.body());
        assertThat(rows.size()).isEqualTo(1);
        var pending = rows.get(0);
        assertThat(pending.path("status").asText()).isEqualTo("PENDING");
        assertThat(pending.path("candidateIssueReportId").asText()).isEqualTo(candidate.getId().toString());

        var modelRequest = mapper.readTree(lastModelRequest.get());
        assertThat(modelRequest.path("model").asText()).isEqualTo("@cf/google/gemma-4-26b-a4b-it");
        assertThat(modelRequest.path("response_format").path("type").asText()).isEqualTo("json_object");
        assertThat(modelRequest.path("store").asBoolean(true)).isFalse();
        var messages = modelRequest.path("messages");
        var modelData = mapper.readTree(messages.get(1).path("content").asText());
        assertThat(modelData.path("source").path("title").asText()).isEqualTo(source.getTitle());
        assertThat(modelData.path("candidates").size()).isEqualTo(1);
        assertThat(modelData.toString()).contains(candidate.getTitle(), candidate.getDescription())
                .doesNotContain(otherTicket.getTitle(), otherTicket.getDescription(), company.getId().toString());

        var suggestionPath = "/" + pending.path("id").asText();
        var confirm = "{\"decision\":\"CONFIRMED\"}";
        var reject = "{\"decision\":\"REJECTED\"}";
        assertThat(request("PATCH", source.getId(), suggestionPath, otherSupport, confirm).statusCode()).isEqualTo(404);
        assertThat(request("PATCH", source.getId(), suggestionPath, employee, confirm).statusCode()).isEqualTo(403);
        var confirmed = request("PATCH", candidate.getId(), suggestionPath, support, confirm);
        assertThat(confirmed.statusCode()).as("confirmation response: %s", confirmed.body()).isEqualTo(200);
        var reviewed = mapper.readTree(confirmed.body());
        assertThat(reviewed.path("status").asText()).isEqualTo("CONFIRMED");
        assertThat(reviewed.path("reviewedBy").asText()).isEqualTo(support.getId().toString());
        assertThat(reviewed.path("reviewedAt").asText()).isNotBlank();
        assertThat(request("PATCH", source.getId(), suggestionPath, support, confirm).statusCode()).isEqualTo(200);
        assertThat(request("PATCH", source.getId(), suggestionPath, support, reject).statusCode()).isEqualTo(409);
        assertThat(request("POST", candidate.getId(), "/scan", support, null).statusCode()).isEqualTo(200);
        assertThat(modelCalls.get()).isEqualTo(1);

        var newCandidate = report(support, "Error de pago", "La pantalla de pago desaparece tras confirmar con tarjeta.", "ES");
        replyWithMatch(99);
        assertThat(request("POST", source.getId(), "/scan", support, null).statusCode()).isEqualTo(503);
        assertThat(mapper.readTree(request("GET", source.getId(), "", support, null).body()).size()).isEqualTo(1);
        modelStatus.set(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(request("POST", source.getId(), "/scan", support, null).statusCode()).isEqualTo(429);
        modelStatus.set(HttpStatus.OK);
        replyWithMatch(1);
        var rescanned = request("POST", source.getId(), "/scan", support, null);
        assertThat(rescanned.statusCode()).as("rescan response: %s", rescanned.body()).isEqualTo(200);
        var newSuggestion = mapper.readTree(rescanned.body()).get(0);
        assertThat(newSuggestion.path("candidateIssueReportId").asText()).isEqualTo(newCandidate.getId().toString());
        var rejected = request("PATCH", source.getId(), "/" + newSuggestion.path("id").asText(), support, reject);
        assertThat(rejected.statusCode()).as("rejection response: %s", rejected.body()).isEqualTo(200);
        assertThat(mapper.readTree(rejected.body()).path("status").asText()).isEqualTo("REJECTED");
        assertThat(reports.findAllById(List.of(source.getId(), candidate.getId(), newCandidate.getId())))
                .hasSize(3).allMatch(ticket -> ticket.getStatus().name().equals("OPEN"));
        assertThat(legacyCoincidences.count()).isEqualTo(coincidenceCount);
    }

    private HttpResponse<String> request(String method, UUID issueId, String suffix, User actor, String body)
            throws IOException, InterruptedException {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/v1/issue-reports/" + issueId
                + "/duplicate-suggestions" + suffix);
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + tokens.generateToken(actor.getPersonalData().email()))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private User user(Company company, Roles role) {
        var id = UUID.randomUUID().toString().substring(0, 8);
        return users.save(new User("User " + id, id + "@example.test", "test-password", false,
                roles.findByName(role).orElseThrow(), company, null, Language.ES));
    }

    private IssueReport report(User actor, String title, String description, String language) {
        return reports.save(new IssueReport(actor.getCompany().getId(), title, description, null, null,
                "MEDIUM", null, actor.getId(), null, language));
    }

    private void replyWithMatch(int candidateNumber) {
        var content = mapper.createObjectNode();
        content.putArray("matches").addObject().put("candidateNumber", candidateNumber)
                .put("reason", "La pantalla queda en blanco después de pagar con tarjeta.");
        var reply = mapper.createObjectNode();
        var choice = reply.putArray("choices").addObject().put("finish_reason", "stop");
        choice.putObject("message").put("content", content.toString());
        modelResponse.set(reply.toString());
    }
}
