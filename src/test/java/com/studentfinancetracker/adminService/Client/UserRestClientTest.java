package com.studentfinancetracker.adminService.Client;

import com.studentfinancetracker.adminService.Client.User.UserData;
import com.studentfinancetracker.adminService.Client.User.UserRestClient;
import com.studentfinancetracker.adminService.Enums.AccountState;
import com.studentfinancetracker.adminService.Exception.UserAccountDeletedException;
import com.studentfinancetracker.adminService.Exception.UserNotFoundException;
import com.studentfinancetracker.adminService.TestData;
import com.studentfinancetracker.testSupportService.FakeUpstream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests UserRestClient against a fake userService that answers in userService's internal JSON
 * shape: the requests it sends, how it reads the answers (a DELETED account included), a 404
 * becoming UserNotFoundException, a 409 for a deleted account becoming UserAccountDeletedException,
 * and that a failing or hanging userService fails the call within the read timeout.
 *
 * Uses: TestData, FakeUpstream.
 */
class UserRestClientTest {

    private static final String SERVICE_TOKEN = "test-service-token";

    private FakeUpstream userService;
    private UserRestClient client;
    private TestData.Users users;

    @BeforeEach
    void setUp() throws IOException {
        TestData.createAdminData();
        users = TestData.getAdminData().users();
        userService = FakeUpstream.start();
        client = new UserRestClient(userService.baseUrl(), SERVICE_TOKEN, Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        userService.close();
    }

    private static String toJson(UserData user) {
        return """
                {"userId":%d,"username":"%s","accountState":"%s","createdAt":"%s"}
                """.formatted(user.userId(), user.username(), user.accountState(), user.createdAt()).strip();
    }

    @Test
    @Tag("authz")
    void setState_patchesTheUsersState_andReturnsTheUpdatedUser() {
        UserData banned = TestData.inState(users.sansarOne(), AccountState.BANNED);
        userService.respond(200, toJson(banned));

        UserData result = client.setState(users.sansarOne().userId(), AccountState.BANNED);

        assertThat(result).isEqualTo(banned);
        assertThat(userService.lastMethod()).isEqualTo("PATCH");
        assertThat(userService.lastPath()).isEqualTo("/internal/users/" + users.sansarOne().userId() + "/state");
        assertThat(userService.lastBody()).contains("\"state\":\"BANNED\"");
        assertThat(userService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void setState_unknownUser_404_becomesUserNotFound() {
        userService.respond(404, "{\"status\":404}");

        assertThatThrownBy(() -> client.setState(users.unknownUser().userId(), AccountState.BANNED))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessage("User not found: " + users.unknownUser().userId());
    }

    @Test
    @Tag("authz")
    void setState_onADeletedAccount_409_becomesUserAccountDeleted() {
        userService.respond(409, "{\"status\":409,\"message\":\"Account is deleted\"}");

        assertThatThrownBy(() -> client.setState(users.deletedUser().userId(), AccountState.ACTIVE))
                .isInstanceOf(UserAccountDeletedException.class)
                .hasMessage("Account is deleted: " + users.deletedUser().userId());
        assertThat(userService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void listUsers_includesADeletedAccount_withItsDeletedState() {
        List<UserData> expected = List.of(users.sansarOne(), users.deletedUser());
        userService.respond(200, expected.stream().map(UserRestClientTest::toJson).collect(Collectors.joining(",", "[", "]")));

        assertThat(client.listUsers()).isEqualTo(expected);
        assertThat(client.listUsers().get(1).accountState()).isEqualTo(AccountState.DELETED);
    }

    @Test
    void getUser_ofADeletedAccount_mapsTheDeletedState() {
        userService.respond(200, toJson(users.deletedUser()));

        assertThat(client.getUser(users.deletedUser().userId())).isEqualTo(users.deletedUser());
    }

    @Test
    void listUsers_mapsEveryUser() {
        List<UserData> expected = List.of(users.sansarOne(), users.sansarTwo());
        userService.respond(200, expected.stream().map(UserRestClientTest::toJson).collect(Collectors.joining(",", "[", "]")));

        assertThat(client.listUsers()).isEqualTo(expected);
        assertThat(userService.lastPath()).isEqualTo("/internal/users");
    }

    @Test
    void getUser_mapsTheUser() {
        userService.respond(200, toJson(users.sansarTwo()));

        assertThat(client.getUser(users.sansarTwo().userId())).isEqualTo(users.sansarTwo());
    }

    @Test
    void getUser_unknownUser_404_becomesUserNotFound() {
        userService.respond(404, "{\"status\":404}");

        assertThatThrownBy(() -> client.getUser(users.unknownUser().userId())).isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void userServiceError_500_propagates_soTheHandlerReturns503() {
        userService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.setState(users.sansarOne().userId(), AccountState.BANNED))
                .isInstanceOf(RestClientException.class);
    }

    @Test
    void hungUserService_failsFast_atTheReadTimeout() {
        userService.respondSlowly(3_000, 200, toJson(users.sansarOne()));

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.getUser(users.sansarOne().userId())).isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

}
