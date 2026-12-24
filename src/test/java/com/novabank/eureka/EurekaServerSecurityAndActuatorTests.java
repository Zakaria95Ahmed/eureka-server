package com.novabank.eureka;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class EurekaServerSecurityAndActuatorTests {

    private static final String VALID_USER = "eureka-test-user";
    private static final String VALID_PASS = "eureka-test-pass-2026";

    @LocalServerPort
    private int serverPort;

    @LocalManagementPort
    private int managementPort;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Test
    void dashboardWithoutCredentialsReturns401() throws Exception {
        HttpResponse<String> response = get(serverPort, "/", null);
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void dashboardWithValidCredentialsReturns200() throws Exception {
        HttpResponse<String> response = get(serverPort, "/", basicAuth(VALID_USER, VALID_PASS));
        assertThat(response.statusCode()).isEqualTo(200);
    }

    @Test
    void dashboardWithInvalidCredentialsReturns401() throws Exception {
        HttpResponse<String> response = get(serverPort, "/", basicAuth(VALID_USER, "wrong-password"));
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void managementHealthAndProbesReturnUpWithoutAuth() throws Exception {
        assertThat(managementPort).isNotEqualTo(serverPort);

        HttpResponse<String> health = get(managementPort, "/actuator/health", null);
        HttpResponse<String> liveness = get(managementPort, "/actuator/health/liveness", null);
        HttpResponse<String> readiness = get(managementPort, "/actuator/health/readiness", null);

        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(health.body()).contains("\"status\":\"UP\"");
        assertThat(liveness.statusCode()).isEqualTo(200);
        assertThat(readiness.statusCode()).isEqualTo(200);
    }

    @Test
    void managementUnexposedEnvEndpointReturns404WithAuthAnd401WithoutAuth() throws Exception {
        HttpResponse<String> withAuth = get(managementPort, "/actuator/env", basicAuth(VALID_USER, VALID_PASS));
        HttpResponse<String> withoutAuth = get(managementPort, "/actuator/env", null);

        assertThat(withAuth.statusCode()).isEqualTo(404);
        assertThat(withoutAuth.statusCode()).isEqualTo(401);
    }

    @Test
    void eurekaApiAllowsPostWithoutCsrfWhenAuthenticatedAndRejectsWithoutAuth() throws Exception {
        HttpRequest unauthenticatedPost = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + "/eureka/apps/TEST-SERVICE"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<String> unauthResponse = httpClient.send(unauthenticatedPost, HttpResponse.BodyHandlers.ofString());
        assertThat(unauthResponse.statusCode()).isEqualTo(401);

        HttpRequest authenticatedPost = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + "/eureka/apps/TEST-SERVICE"))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", basicAuth(VALID_USER, VALID_PASS))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<String> authResponse = httpClient.send(authenticatedPost, HttpResponse.BodyHandlers.ofString());
        // CSRF disabled for /eureka/** -> request is NOT rejected with 403 Forbidden (reaches Eureka resource)
        assertThat(authResponse.statusCode()).isNotEqualTo(403).isNotEqualTo(401);
    }

    private HttpResponse<String> get(int port, String path, String authHeader) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(5))
                .GET();
        if (authHeader != null) {
            builder.header("Authorization", authHeader);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String basicAuth(String username, String password) {
        String encoded = Base64.getEncoder()
                .encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
        return "Basic " + encoded;
    }

    @org.junit.jupiter.api.Test
    void prometheusEndpointOnManagementPortExposesMetricsWithoutAuth(
            @org.springframework.beans.factory.annotation.Autowired org.springframework.core.env.Environment environment)
            throws Exception {
        Integer managementPort = environment.getProperty("local.management.port", Integer.class);
        org.junit.jupiter.api.Assertions.assertNotNull(managementPort, "management port was not resolved");
        java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder()
                .version(java.net.http.HttpClient.Version.HTTP_1_1)
                .build();
        java.net.http.HttpRequest request = java.net.http.HttpRequest
                .newBuilder(java.net.URI.create("http://127.0.0.1:" + managementPort + "/actuator/prometheus"))
                .GET()
                .build();
        java.net.http.HttpResponse<String> response =
                client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
        org.junit.jupiter.api.Assertions.assertEquals(200, response.statusCode());
        org.junit.jupiter.api.Assertions.assertTrue(response.body().contains("jvm_memory_used_bytes"),
                "jvm metrics are missing from the prometheus output");
        org.junit.jupiter.api.Assertions.assertTrue(response.body().contains("application=\""),
                "the application tag is missing from the prometheus output");
    }
}