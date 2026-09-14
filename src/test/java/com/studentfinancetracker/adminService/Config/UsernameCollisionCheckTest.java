package com.studentfinancetracker.adminService.Config;

import com.studentfinancetracker.adminService.Model.Admin;
import com.studentfinancetracker.adminService.Repository.AdminRepository;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Tests adminService's UsernameCollisionCheck: startup fails when two stored admin usernames are
 * the same after trimming and lowercasing, because one admin's login would then resolve to the
 * other admin's account. The error lists every colliding group and no clean name.
 *
 * Uses: TestData.
 */
@ExtendWith(MockitoExtension.class)
@Tag("authz")
class UsernameCollisionCheckTest {

    @Mock
    private AdminRepository adminRepository;

    private UsernameCollisionCheck check;
    private TestData.Admins admins;

    @BeforeEach
    void setUp() {
        TestData.createAdminData();
        admins = TestData.getAdminData().admins();
        check = new UsernameCollisionCheck(adminRepository);
    }

    private void runCheck() {
        check.run(new DefaultApplicationArguments());
    }

    @Test
    void savedAdmins_areDistinct_bootCleanly() {
        when(adminRepository.findAll()).thenReturn(admins.savedAdmins());

        assertThatCode(this::runCheck).doesNotThrowAnyException();
    }

    @Test
    void emptyTable_bootsCleanly() {
        when(adminRepository.findAll()).thenReturn(List.of());

        assertThatCode(this::runCheck).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.adminService.TestData#twinsOfAdminOne")
    void adminOne_plusAnyTwin_failsBoot_andListsBoth(Admin twin) {
        Admin one = admins.adminOne();
        when(adminRepository.findAll()).thenReturn(List.of(one, twin));

        assertThatThrownBy(this::runCheck)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("{" + one.getUsername() + ", " + twin.getUsername() + "}");
    }

    @Test
    void multipleCollisionGroups_areAllListed_andCleanAdminsAreNot() {
        Admin one = admins.adminOne();
        Admin capitalized = admins.twinsOfAdminOne().get("capitalized");
        Admin two = admins.adminTwo();
        Admin twinOfTwo = admins.twinOfAdminTwo();
        Admin large = admins.largeIdAdmin();
        when(adminRepository.findAll()).thenReturn(List.of(one, capitalized, two, twinOfTwo, large));

        assertThatThrownBy(this::runCheck)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("{" + one.getUsername() + ", " + capitalized.getUsername() + "}")
                .hasMessageContaining("{" + two.getUsername() + ", " + twinOfTwo.getUsername() + "}")
                .hasMessageNotContaining(large.getUsername());
    }

}
