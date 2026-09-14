package com.studentfinancetracker.adminService.Config;

import com.studentfinancetracker.adminService.Repository.AdminRepository;
import com.studentfinancetracker.adminService.Service.AdminService;
import com.studentfinancetracker.adminService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;

import static com.studentfinancetracker.adminService.TestData.PASSWORD_OF_72_BYTES;
import static com.studentfinancetracker.adminService.TestData.RAW_PASSWORD;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Tests AdminBootstrapRunner: the application never starts without an admin, never starts with an
 * invalid bootstrap username or password, and never seeds a second admin over existing ones.
 *
 * Uses: TestData.
 */
@ExtendWith(MockitoExtension.class)
@Tag("authz")
class AdminBootstrapRunnerTest {

    @Mock
    private AdminRepository adminRepository;

    @Mock
    private AdminService adminService;

    private String adminOneUsername;

    @BeforeEach
    void setUp() {
        TestData.createAdminData();
        adminOneUsername = TestData.getAdminData().admins().adminOne().getUsername();
    }

    private void runWith(String username, String password) {
        new AdminBootstrapRunner(adminRepository, adminService, username, password)
                .run(new DefaultApplicationArguments());
    }

    @Test
    void adminsAlreadyExist_doesNothing_evenWithNoEnvVars() {
        when(adminRepository.count()).thenReturn(1L);

        runWith("", "");

        verifyNoInteractions(adminService);
    }

    @Test
    void emptyTable_withValidEnv_seedsTheFirstAdmin() {
        when(adminRepository.count()).thenReturn(0L);

        runWith(adminOneUsername, RAW_PASSWORD);

        verify(adminService, times(1)).seedBootstrapAdmin(adminOneUsername, RAW_PASSWORD);
    }

    @Test
    void seedUsername_isTrimmedAndLowercased() {
        when(adminRepository.count()).thenReturn(0L);

        runWith("  Admin_One  ", RAW_PASSWORD);

        verify(adminService, times(1)).seedBootstrapAdmin(adminOneUsername, RAW_PASSWORD);
    }

    @Test
    void passwordsAtTheLimits_areAccepted() {
        when(adminRepository.count()).thenReturn(0L);

        runWith(adminOneUsername, "12345678");
        runWith(adminOneUsername, "p".repeat(72));
        runWith(adminOneUsername, PASSWORD_OF_72_BYTES);

        verify(adminService, times(3)).seedBootstrapAdmin(eq(adminOneUsername), anyString());
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.adminService.TestData#badBootstrapEnv")
    void badEnv_onAnEmptyTable_refusesToBoot_andSeedsNothing(String username, String password, String expectedMessage) {
        when(adminRepository.count()).thenReturn(0L);

        assertThatThrownBy(() -> runWith(username, password))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expectedMessage);

        verifyNoInteractions(adminService);
    }

    private static String eq(String value) {
        return org.mockito.ArgumentMatchers.eq(value);
    }

}
