package com.acme.tickit.tickitbackend;

import com.acme.tickit.tickitbackend.iam.application.internal.outboundservices.HashingService;
import com.acme.tickit.tickitbackend.iam.domain.model.aggregates.Company;
import com.acme.tickit.tickitbackend.iam.domain.model.aggregates.User;
import com.acme.tickit.tickitbackend.iam.domain.model.valueobjects.Roles;
import com.acme.tickit.tickitbackend.iam.infrastructure.persistence.jpa.repositories.CompanyRepository;
import com.acme.tickit.tickitbackend.iam.infrastructure.persistence.jpa.repositories.RoleRepository;
import com.acme.tickit.tickitbackend.iam.infrastructure.persistence.jpa.repositories.UserRepository;
import com.acme.tickit.tickitbackend.iam.infrastructure.tokens.jwt.services.TokenServiceImpl;
import com.acme.tickit.tickitbackend.shared.domain.model.valueobjects.Language;
import com.acme.tickit.tickitbackend.troubleshooting.infrastructure.persistence.jpa.configuration.LegacyIssueDescriptionMigration;
import com.acme.tickit.tickitbackend.troubleshooting.domain.model.aggregates.IssueReport;
import com.acme.tickit.tickitbackend.troubleshooting.infrastructure.persistence.jpa.repositories.IssueReportRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("render")
@EnabledIfEnvironmentVariable(named = "TICKIT_TEST_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "authorization.jwt.secret=render-regression-local-test-signing-secret"
})
class RenderDemoRegressionTests {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("TICKIT_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("TICKIT_TEST_DB_USERNAME"));
        registry.add("spring.datasource.password", () -> System.getenv("TICKIT_TEST_DB_PASSWORD"));
    }

    @Autowired private CompanyRepository companies;
    @Autowired private UserRepository users;
    @Autowired private RoleRepository roles;
    @Autowired private TokenServiceImpl tokens;
    @Autowired @Qualifier("hashingServiceImpl") private HashingService hashing;
    @Autowired private IssueReportRepository issueReports;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcClient database;
    @Autowired private LegacyIssueDescriptionMigration migration;
    @LocalServerPort private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void demoSupportsTicketListsOptionalCompanyRoleAndCompanySummary() throws Exception {
        var company = companies.save(new Company("Demo Empresa", null, null, false, false, "Demo Empresa"));
        var other = companies.save(new Company("Otra Empresa", null, null, false, false, "Otra Empresa"));
        var author = users.save(new User("Empleado demo", UUID.randomUUID() + "@example.test",
                "demo-test-password", false, roles.findByName(Roles.EMPLOYEE).orElseThrow(), company, null, Language.ES));
        var token = tokens.generateToken(author.getPersonalData().email());
        var reportsPath = "/api/v1/issue-reports/" + company.getId();
        var originalText = "Descripción con tildes y símbolo ñ para PostgreSQL.";
        var payload = mapper.writeValueAsString(Map.of("companyId", company.getId(), "title", "Pago en blanco",
                "description", originalText, "severity", "MEDIUM", "reporterId", author.getId()));
        var boundary = "tickit-regression";
        var multipart = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"issueReport\"\r\n"
                + "Content-Type: application/json\r\n\r\n" + payload + "\r\n--" + boundary + "--\r\n";
        var created = call(request("/api/v1/issue-reports/issue-report", token)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofString(multipart)));
        assertThat(created.statusCode()).as("Ticket creation: %s", created.body()).isEqualTo(201);
        var id = UUID.fromString(mapper.readTree(created.body()).path("id").asText());
        assertThat(call(request(reportsPath + "/issue-reports", token)).body()).contains(originalText);

        var oid = database.sql("select lo_from_bytea(0, convert_to(:description, 'UTF8'))::text")
                .param("description", originalText).query(String.class).single();
        database.sql("update tickit.issue_reports set description=:oid where id=:id")
                .param("oid", oid).param("id", id).update();
        migration.run(new DefaultApplicationArguments());
        migration.run(new DefaultApplicationArguments());
        for (var suffix : new String[]{"/issue-reports", "/filter", "/filter?title=PAGO&severity=MEDIUM&status=OPEN"}) {
            var response = call(request(reportsPath + suffix, token));
            assertThat(response.statusCode()).as("%s: %s", suffix, response.body()).isEqualTo(200);
            assertThat(mapper.readTree(response.body()).get(0).path("description").asText()).isEqualTo(originalText);
        }

        var preflight = call(request("/api/v1/issue-reports/" + id + "/status", null)
                .header("Origin", "https://frontend.example.test")
                .header("Access-Control-Request-Method", "PATCH")
                .header("Access-Control-Request-Headers", "authorization,content-type")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody()));
        assertThat(preflight.statusCode()).isEqualTo(200);
        assertThat(preflight.headers().firstValue("Access-Control-Allow-Methods")).hasValueSatisfying(
                methods -> assertThat(methods).contains("PATCH"));

        var summaryPath = "/api/v1/companies/" + company.getId();
        assertThat(call(request(summaryPath, null)).statusCode()).isEqualTo(401);
        assertThat(call(request("/api/v1/companies/" + other.getId(), token)).statusCode()).isEqualTo(404);
        var summary = call(request(summaryPath, token));
        assertThat(summary.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(summary.body()).path("code").asText()).isEqualTo(company.getCode().code());
        assertThat(summary.body()).doesNotContain("jiraPassword");
        var profile = call(request("/api/v1/users/" + author.getId(), token));
        assertThat(profile.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(profile.body()).path("createdAt").asText()).isNotBlank();
    }

    @Test
    void assignedItUserCanReleaseActiveReportAndAnotherMemberCanTakeIt() throws Exception {
        var company = companies.save(new Company("Release regression", null, null, false, false, "Release regression"));
        var assignee = createItUser(company);
        var otherMember = createItUser(company);
        var assignedToken = tokens.generateToken(assignee.getPersonalData().email());
        var otherToken = tokens.generateToken(otherMember.getPersonalData().email());
        var report = issueReports.save(new IssueReport(company.getId(), "Release test", "Test report",
                null, null, "MEDIUM", null, assignee.getId(), "", "ES"));
        var path = "/api/v1/issue-reports/" + report.getId();
        var assigneePath = path + "/assignee";
        var release = "{\"assigneeId\":null}";

        assertThat(patch(assigneePath, assignedToken, mapper.writeValueAsString(
                Map.of("assigneeId", assignee.getId()))).statusCode()).isEqualTo(200);
        assertThat(patch(path + "/status", assignedToken, "{\"status\":\"IN_PROGRESS\"}").statusCode()).isEqualTo(200);

        for (var invalid : new String[]{"{}", "{\"assigneeId\":\"\"}", "{\"assigneeId\":\"not-a-uuid\"}",
                "{\"assigneeId\":123}", "{\"assigneeId\":", "null"}) {
            assertThat(patch(assigneePath, assignedToken, invalid).statusCode()).as(invalid).isEqualTo(400);
        }
        assertThat(patch(assigneePath, null, release).statusCode()).isEqualTo(401);
        assertThat(patch(assigneePath, otherToken, release).statusCode()).isEqualTo(403);

        var released = patch(assigneePath, assignedToken, release);
        assertThat(released.statusCode()).as(released.body()).isEqualTo(200);
        var releasedReport = mapper.readTree(released.body());
        assertThat(releasedReport.path("assigneeId").isNull()).isTrue();
        assertThat(releasedReport.path("status").asText()).isEqualTo("OPEN");
        var persistedReport = issueReports.findById(report.getId()).orElseThrow();
        assertThat(persistedReport.getAssigneeId()).isNull();
        assertThat(persistedReport.getStatus().name()).isEqualTo("OPEN");
        assertThat(patch(assigneePath, assignedToken, release).statusCode()).isEqualTo(409);

        assertThat(patch(assigneePath, otherToken, mapper.writeValueAsString(
                Map.of("assigneeId", otherMember.getId()))).statusCode()).isEqualTo(200);
        for (var terminal : new String[]{"CLOSED", "CANCELLED"}) {
            assertThat(patch(path + "/status", otherToken, mapper.writeValueAsString(Map.of("status", terminal)))
                    .statusCode()).isEqualTo(200);
            assertThat(patch(assigneePath, otherToken, release).statusCode()).isEqualTo(409);
            assertThat(issueReports.findById(report.getId()).orElseThrow().getAssigneeId().userId())
                    .isEqualTo(otherMember.getId());
        }
    }

    @Test
    void onboardingPersistsAcrossSignInsAndCanOnlyBeCompletedByItsOwner() throws Exception {
        var company = companies.save(new Company("Onboarding regression", null, null, false, false, "Onboarding regression"));
        var user = createItUser(company);
        var otherUser = createItUser(company);
        var signInBody = mapper.writeValueAsString(Map.of(
                "email", user.getPersonalData().email(), "password", "demo-test-password"));
        var signInPath = "/api/v1/authentication/sign-in";
        var firstSignIn = call(jsonRequest(signInPath, null, "POST", signInBody));
        assertThat(firstSignIn.statusCode()).as(firstSignIn.body()).isEqualTo(200);
        var session = mapper.readTree(firstSignIn.body());
        assertThat(session.path("onboardingCompleted")).isEqualTo(mapper.readTree("false"));

        var token = session.path("token").asText();
        var profile = "/api/v1/users/" + user.getId();
        var onboarding = profile + "/onboarding";
        assertThat(mapper.readTree(call(request(profile, token)).body()).path("onboardingCompleted")).isEqualTo(mapper.readTree("false"));
        var complete = "{\"onboardingCompleted\":true}";
        assertThat(patch(onboarding, null, complete).statusCode()).isEqualTo(401);
        assertThat(patch("/api/v1/users/" + otherUser.getId() + "/onboarding", token, complete).statusCode()).isEqualTo(403);
        for (var invalid : new String[]{"{}", "{\"onboardingCompleted\":false}", "{\"onboardingCompleted\":\"true\"}"}) {
            assertThat(patch(onboarding, token, invalid).statusCode()).as(invalid).isEqualTo(400);
        }

        assertThat(patch(onboarding, token, complete).statusCode()).isEqualTo(204);
        assertThat(patch(onboarding, token, complete).statusCode()).isEqualTo(204);
        assertThat(mapper.readTree(call(request(profile, token)).body()).path("onboardingCompleted")).isEqualTo(mapper.readTree("true"));
        var nextSignIn = call(jsonRequest(signInPath, null, "POST", signInBody));
        assertThat(nextSignIn.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(nextSignIn.body()).path("onboardingCompleted")).isEqualTo(mapper.readTree("true"));
        assertThat(users.findById(otherUser.getId()).orElseThrow().isOnboardingCompleted()).isFalse();
    }

    private User createItUser(Company company) {
        return users.save(new User("IT regression", UUID.randomUUID() + "@example.test",
                hashing.encode("demo-test-password"), false, roles.findByName(Roles.IT_MEMBER).orElseThrow(),
                company, null, Language.ES));
    }

    private HttpResponse<String> patch(String path, String token, String body) throws Exception {
        return call(jsonRequest(path, token, "PATCH", body));
    }

    private HttpRequest.Builder jsonRequest(String path, String token, String method, String body) {
        return request(path, token).header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body));
    }

    private HttpRequest.Builder request(String path, String token) {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return request;
    }

    private HttpResponse<String> call(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
