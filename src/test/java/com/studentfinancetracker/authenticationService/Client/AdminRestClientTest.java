package com.studentfinancetracker.authenticationService.Client;

import com.studentfinancetracker.authenticationService.Client.Admin.AdminData;
import com.studentfinancetracker.authenticationService.Client.Admin.AdminRestClient;
import com.studentfinancetracker.authenticationService.Exception.InvalidCredentialsException;
import com.studentfinancetracker.authenticationService.TestData;
import com.studentfinancetracker.testSupportService.FakeUpstream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;

import static com.studentfinancetracker.authenticationService.TestData.RAW_PASSWORD;
import static com.studentfinancetracker.authenticationService.TestData.SERVICE_TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests authenticationService's AdminRestClient against a fake adminService: the verify request
 * with the service token, a 401 becoming InvalidCredentialsException, and a failing or hanging
 * adminService failing the call within the read timeout.
 *
 * Uses: TestData, FakeUpstream.
 */
class AdminRestClientTest {

    private FakeUpstream adminService;
    private AdminRestClient client;
    private AdminData adminOne;

    @BeforeEach
    void setUp() throws IOException {
        TestData.createAuthData();
        adminOne = TestData.getAuthData().adminOne();
        adminService = FakeUpstream.start();
        client = new AdminRestClient(adminService.baseUrl(), SERVICE_TOKEN, Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        adminService.close();
    }

    @Test
    @Tag("authz")
    void verify_returnsTheAdmin_viaTheInternalEndpoint_withTheServiceToken() {
        adminService.respond(200, "{\"adminId\":%d,\"username\":\"%s\"}".formatted(adminOne.adminId(), adminOne.username()));

        assertThat(client.verify(adminOne.username(), RAW_PASSWORD)).isEqualTo(adminOne);
        assertThat(adminService.lastMethod()).isEqualTo("POST");
        assertThat(adminService.lastPath()).isEqualTo("/internal/admins/verify");
        assertThat(adminService.lastBody()).contains("\"username\":\"" + adminOne.username() + "\"");
        assertThat(adminService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void verify_401_becomesInvalidCredentials() {
        adminService.respond(401, "{\"status\":401}");

        assertThatThrownBy(() -> client.verify(adminOne.username(), RAW_PASSWORD)).isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void adminServiceError_500_propagates_soTheHandlerReturns503() {
        adminService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.verify(adminOne.username(), RAW_PASSWORD)).isInstanceOf(RestClientException.class);
    }

    @Test
    void hungAdminService_failsFast_atTheReadTimeout() {
        adminService.respondSlowly(3_000, 200, "{}");

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.verify(adminOne.username(), RAW_PASSWORD)).isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

}
