package com.studentfinancetracker.authenticationService.Client;

import com.studentfinancetracker.authenticationService.Client.User.UserData;
import com.studentfinancetracker.authenticationService.Client.User.UserRestClient;
import com.studentfinancetracker.authenticationService.Exception.IncorrectPasswordException;
import com.studentfinancetracker.authenticationService.Exception.InvalidCredentialsException;
import com.studentfinancetracker.authenticationService.Exception.RegistrationFailedException;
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
import static com.studentfinancetracker.authenticationService.TestData.WRONG_PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests authenticationService's UserRestClient against a fake userService: register, verify,
 * fetchById, and the two account-deletion calls checkPassword and markDeleted, with userService's
 * real refusal reason passed on and a generic reason when it cannot be read.
 *
 * Uses: TestData, FakeUpstream.
 *
 * Notes:
 *   - fetchById sits on the path of every request with a USER token, so its 404 and 500 answers
 *     decide what AccountStateCache does: a 404 locks the user out, and a 500 throws so the cache
 *     serves the last known state.
 *   - The timeouts are fixed at 2 seconds and are not configurable.
 *   - checkPassword's 401 becomes IncorrectPasswordException (400 "Password is incorrect"), not
 *     InvalidCredentialsException: the caller is signed in, so a 401 would read as a dead token.
 */
class UserRestClientTest {

    private FakeUpstream userService;
    private UserRestClient client;
    private TestData.AuthData data;

    @BeforeEach
    void setUp() throws IOException {
        TestData.createAuthData();
        data = TestData.getAuthData();
        userService = FakeUpstream.start();
        client = new UserRestClient(userService.baseUrl(), SERVICE_TOKEN);
    }

    @AfterEach
    void tearDown() {
        userService.close();
    }

    private static String toJson(UserData user) {
        return "{\"userId\":%d,\"username\":\"%s\",\"accountState\":\"%s\",\"createdAt\":\"2026-01-15T12:00:00\"}"
                .formatted(user.userId(), user.username(), user.accountState());
    }

    @Test
    @Tag("authz")
    void register_postsTheCredentials_withTheServiceToken() {
        userService.respond(200, toJson(data.sansarOne()));

        UserData result = client.register(data.sansarOne().username(), RAW_PASSWORD);

        assertThat(result).isEqualTo(data.sansarOne());
        assertThat(userService.lastMethod()).isEqualTo("POST");
        assertThat(userService.lastPath()).isEqualTo("/internal/users");
        assertThat(userService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void register_400_carriesUserServicesRealReason() {
        userService.respond(400, "{\"timestamp\":\"2026-01-15T12:00:00\",\"status\":400,\"error\":\"Bad Request\","
                + "\"message\":\"Username must be 3-30 characters using only lowercase letters, digits, and underscore.\",\"details\":[]}");

        assertThatThrownBy(() -> client.register("bad name", RAW_PASSWORD))
                .isInstanceOf(RegistrationFailedException.class)
                .hasMessageStartingWith("Username must be 3-30 characters");
    }

    @Test
    void register_400_withAnUnreadableBody_fallsBackToAGenericReason() {
        userService.respond(400, "not json at all");

        assertThatThrownBy(() -> client.register(data.sansarOne().username(), RAW_PASSWORD))
                .isInstanceOf(RegistrationFailedException.class)
                .hasMessage("Registration failed — check the username and password.");
    }

    @Test
    void verify_returnsTheUserIncludingAccountState() {
        userService.respond(200, toJson(data.bannedUser()));

        assertThat(client.verify(data.bannedUser().username(), RAW_PASSWORD).accountState()).isEqualTo("BANNED");
        assertThat(userService.lastPath()).isEqualTo("/internal/users/verify");
    }

    @Test
    void verify_401_becomesInvalidCredentials() {
        userService.respond(401, "{\"status\":401}");

        assertThatThrownBy(() -> client.verify(data.sansarOne().username(), RAW_PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void fetchById_returnsTheUser() {
        userService.respond(200, toJson(data.sansarOne()));

        assertThat(client.fetchById(data.sansarOne().userId())).isEqualTo(data.sansarOne());
        assertThat(userService.lastMethod()).isEqualTo("GET");
        assertThat(userService.lastPath()).isEqualTo("/internal/users/" + data.sansarOne().userId());
    }

    @Test
    void fetchById_404_isNull_soTheCacheLocksTheUserOut() {
        userService.respond(404, "{\"status\":404}");

        assertThat(client.fetchById(99L)).isNull();
    }

    @Test
    void fetchById_500_throws_soTheCacheFailsOpen() {
        userService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.fetchById(data.sansarOne().userId())).isInstanceOf(RestClientException.class);
    }

    @Test
    @Tag("authz")
    void checkPassword_postsThePasswordForThatUser_withTheServiceToken() {
        userService.respond(200, toJson(data.sansarOne()));

        UserData result = client.checkPassword(data.sansarOne().userId(), RAW_PASSWORD);

        assertThat(result).isEqualTo(data.sansarOne());
        assertThat(userService.lastMethod()).isEqualTo("POST");
        assertThat(userService.lastPath()).isEqualTo("/internal/users/" + data.sansarOne().userId() + "/password-check");
        assertThat(userService.lastBody()).isEqualTo("{\"password\":\"" + RAW_PASSWORD + "\"}");
        assertThat(userService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void checkPassword_401_becomesIncorrectPassword_notInvalidCredentials() {
        userService.respond(401, "{\"status\":401}");

        assertThatThrownBy(() -> client.checkPassword(data.sansarOne().userId(), WRONG_PASSWORD))
                .isExactlyInstanceOf(IncorrectPasswordException.class)
                .hasMessage("Password is incorrect");
    }

    @Test
    void checkPassword_500_throws_soTheHandlerReturns503() {
        userService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.checkPassword(data.sansarOne().userId(), RAW_PASSWORD))
                .isInstanceOf(RestClientException.class);
    }

    @Test
    @Tag("authz")
    void markDeleted_postsToThatUsersDeletePath_withTheServiceToken_andReturnsTheTombstone() {
        userService.respond(200, toJson(data.deletedSansarOne()));

        UserData result = client.markDeleted(data.sansarOne().userId());

        assertThat(result).isEqualTo(data.deletedSansarOne());
        assertThat(userService.lastMethod()).isEqualTo("POST");
        assertThat(userService.lastPath()).isEqualTo("/internal/users/" + data.sansarOne().userId() + "/delete");
        assertThat(userService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void markDeleted_500_throws_soTheHandlerReturns503() {
        userService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.markDeleted(data.sansarOne().userId())).isInstanceOf(RestClientException.class);
    }

    @Test
    void hungUserService_failsTheDeletionFast_atTheTwoSecondTimeout() {
        userService.respondSlowly(4_000, 200, toJson(data.deletedSansarOne()));

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.markDeleted(data.sansarOne().userId())).isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(3_500);
    }

    @Test
    void hungUserService_givesUpAtTheTwoSecondTimeout() {
        userService.respondSlowly(4_000, 200, toJson(data.sansarOne()));

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.fetchById(data.sansarOne().userId())).isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(3_500);
    }

}
