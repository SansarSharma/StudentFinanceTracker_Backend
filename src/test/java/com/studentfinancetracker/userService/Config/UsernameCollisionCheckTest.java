package com.studentfinancetracker.userService.Config;

import com.studentfinancetracker.userService.Model.User;
import com.studentfinancetracker.userService.Repository.UserRepository;
import com.studentfinancetracker.userService.TestData;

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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests UsernameCollisionCheck: distinct stored usernames start cleanly, even with a name that
 * breaks the newer username rule, and so does an empty table; a username stored next to any of its
 * twins stops startup with a message listing both; and when several groups collide, every group is
 * listed and the clean names are not.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - Tagged authz because existing usernames that differ only by case or surrounding spaces would
 *     let one account log in as the other.
 *   - The check looks only for duplicates; legacyUser ('legacy.user') breaks the username rule but
 *     is not a collision.
 */
@ExtendWith(MockitoExtension.class)
@Tag("authz")
class UsernameCollisionCheckTest {

    @Mock
    private UserRepository userRepository;

    private UsernameCollisionCheck check;
    private TestData.Users users;

    @BeforeEach
    void setUp() {
        TestData.createUsers();
        users = TestData.getUsers();
        check = new UsernameCollisionCheck(userRepository);
    }

    private void runCheck() {
        check.run(new DefaultApplicationArguments());
    }

    @Test
    void savedUsers_areDistinct_bootCleanly_evenWithALegacyName() {
        when(userRepository.findAll()).thenReturn(users.savedUsers());

        assertThatCode(this::runCheck).doesNotThrowAnyException();
        verify(userRepository, times(1)).findAll();
    }

    @Test
    void emptyTable_bootsCleanly() {
        when(userRepository.findAll()).thenReturn(List.of());

        assertThatCode(this::runCheck).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.userService.TestData#twinsOfUserOne")
    void userOne_plusAnyTwin_failsBoot_andListsBoth(User twin) {
        User one = users.validUserOne();
        when(userRepository.findAll()).thenReturn(List.of(one, twin));

        assertThatThrownBy(this::runCheck)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("{" + one.getUsername() + ", " + twin.getUsername() + "}");
    }

    @Test
    void multipleCollisionGroups_areAllListed_andCleanUsersAreNot() {
        User one = users.validUserOne();
        User capitalized = users.twinsOfUserOne().get("capitalized");
        User upper = users.twinsOfUserOne().get("upper case");
        User two = users.validUserTwo();
        User twinOfTwo = users.twinOfUserTwo();
        User legacy = users.legacyUser();
        when(userRepository.findAll()).thenReturn(List.of(one, capitalized, upper, two, twinOfTwo, legacy));

        assertThatThrownBy(this::runCheck)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("{" + one.getUsername() + ", " + capitalized.getUsername() + ", " + upper.getUsername() + "}")
                .hasMessageContaining("{" + two.getUsername() + ", " + twinOfTwo.getUsername() + "}")
                .hasMessageNotContaining(legacy.getUsername());
    }

}
