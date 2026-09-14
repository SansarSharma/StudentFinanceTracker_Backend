package com.studentfinancetracker.authenticationService.Service;

import com.studentfinancetracker.authenticationService.Client.User.UserClient;
import com.studentfinancetracker.authenticationService.Client.User.UserData;
import com.studentfinancetracker.authenticationService.TestData;
import com.studentfinancetracker.testSupportService.MutableClock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Tests AccountStateCache, the 30-second cache of whether each user is active, behind the ban
 * window.
 *
 * Uses: TestData, MutableClock.
 *
 * Notes:
 *   - When userService cannot be reached, the last known state is served and re-armed for one more
 *     period: a known ban stays a ban, and a user the cache knows nothing about counts as active.
 *   - Trade-off: that default for an unknown user is held for up to 30 seconds, even if userService
 *     recovers sooner and would answer BANNED.
 *   - The login path records the state it has just read from userService, and that state wins over
 *     an older lookup that finishes later.
 *   - The wall clock can step backwards; an entry from the future counts as expired, so a step back
 *     never extends an entry's life.
 */
@ExtendWith(MockitoExtension.class)
@Tag("authz")
class AccountStateCacheTest {

    private static final Duration TTL = Duration.ofSeconds(30);

    @Mock
    private UserClient userClient;

    private MutableClock clock;
    private AccountStateCache cache;
    private TestData.AuthData data;

    @BeforeEach
    void setUp() {
        TestData.createAuthData();
        data = TestData.getAuthData();
        clock = new MutableClock();
        cache = new AccountStateCache(userClient, clock);
    }

    private static UserData inState(UserData user, String state) {
        return new UserData(user.userId(), user.username(), state);
    }

    @Test
    void activeUser_isActive() {
        UserData sansarOne = data.sansarOne();
        when(userClient.fetchById(sansarOne.userId())).thenReturn(sansarOne);

        assertThat(cache.isActive(sansarOne.userId())).isTrue();
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.authenticationService.TestData#nonActiveUsers")
    void suspendedOrBannedUser_isNotActive(UserData blocked) {
        when(userClient.fetchById(blocked.userId())).thenReturn(blocked);

        assertThat(cache.isActive(blocked.userId())).isFalse();
    }

    @Test
    void anyStateOtherThanExactlyACTIVE_isNotActive_failsClosed() {
        UserData odd = new UserData(data.sansarOne().userId(), "sansarone", "active");
        when(userClient.fetchById(odd.userId())).thenReturn(odd);

        assertThat(cache.isActive(odd.userId())).isFalse();
    }

    @Test
    void deletedUser_404_isNotActive() {
        when(userClient.fetchById(99L)).thenReturn(null);

        assertThat(cache.isActive(99L)).isFalse();
    }

    @Test
    void withinTheTtl_theAnswerIsCached_andUserServiceIsAskedOnce() {
        UserData sansarOne = data.sansarOne();
        when(userClient.fetchById(sansarOne.userId())).thenReturn(sansarOne);

        cache.isActive(sansarOne.userId());
        clock.advance(TTL.minusMillis(1));
        cache.isActive(sansarOne.userId());

        verify(userClient, times(1)).fetchById(sansarOne.userId());
    }

    @Test
    void atExactly30Seconds_theStateIsFetchedAgain_soABanTakesEffect() {
        UserData sansarOne = data.sansarOne();
        UserData nowBanned = inState(sansarOne, "BANNED");
        when(userClient.fetchById(sansarOne.userId())).thenReturn(sansarOne, nowBanned);

        assertThat(cache.isActive(sansarOne.userId())).isTrue();
        clock.advance(TTL);

        assertThat(cache.isActive(sansarOne.userId())).isFalse();
        verify(userClient, times(2)).fetchById(sansarOne.userId());
    }

    @Test
    void eachUser_isCachedSeparately() {
        UserData sansarOne = data.sansarOne();
        UserData banned = data.bannedUser();
        when(userClient.fetchById(sansarOne.userId())).thenReturn(sansarOne);
        when(userClient.fetchById(banned.userId())).thenReturn(banned);

        assertThat(cache.isActive(sansarOne.userId())).isTrue();
        assertThat(cache.isActive(banned.userId())).isFalse();
        verify(userClient, times(1)).fetchById(sansarOne.userId());
        verify(userClient, times(1)).fetchById(banned.userId());
    }

    @Nested
    class WhenUserServiceIsDown {

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.authenticationService.TestData#nonActiveUsers")
        void aUserKnownToBeBlocked_staysBlocked_theOutageDoesNotUnbanThem(UserData blocked) {
            when(userClient.fetchById(blocked.userId()))
                    .thenReturn(blocked)
                    .thenThrow(new ResourceAccessException("down"));

            assertThat(cache.isActive(blocked.userId())).isFalse();
            clock.advance(TTL);

            assertThat(cache.isActive(blocked.userId())).as("a failed lookup must not overwrite a known ban").isFalse();
        }

        @Test
        void aUserKnownToBeActive_staysActive_soAnOutageDoesNotLogEveryoneOut() {
            UserData sansarOne = data.sansarOne();
            when(userClient.fetchById(sansarOne.userId()))
                    .thenReturn(sansarOne)
                    .thenThrow(new ResourceAccessException("down"));

            assertThat(cache.isActive(sansarOne.userId())).isTrue();
            clock.advance(TTL);

            assertThat(cache.isActive(sansarOne.userId())).isTrue();
        }

        @Test
        void aUserNeverSeenBefore_defaultsToActive_availabilityOverABoundedWindow() {
            when(userClient.fetchById(data.sansarOne().userId())).thenThrow(new ResourceAccessException("down"));

            assertThat(cache.isActive(data.sansarOne().userId())).isTrue();
        }

        @Test
        void theDefaultForAnUnknownUser_isHeldForOneTtl_thenTheRealStateWins_documented() {
            UserData banned = data.bannedUser();
            when(userClient.fetchById(banned.userId()))
                    .thenThrow(new ResourceAccessException("down"))
                    .thenReturn(banned);

            assertThat(cache.isActive(banned.userId())).isTrue();
            clock.advance(TTL.minusMillis(1));
            assertThat(cache.isActive(banned.userId())).isTrue();
            clock.advance(Duration.ofMillis(1));
            assertThat(cache.isActive(banned.userId())).isFalse();
        }

        @Test
        void theLastKnownAnswer_isReArmedForOneTtl_soAnOutageIsNotHammeredOnEveryRequest() {
            UserData banned = data.bannedUser();
            when(userClient.fetchById(banned.userId()))
                    .thenReturn(banned)
                    .thenThrow(new ResourceAccessException("down"));

            cache.isActive(banned.userId());
            clock.advance(TTL);
            cache.isActive(banned.userId());
            clock.advance(Duration.ofSeconds(10));
            cache.isActive(banned.userId());
            clock.advance(Duration.ofSeconds(10));
            assertThat(cache.isActive(banned.userId())).isFalse();

            verify(userClient, times(2)).fetchById(banned.userId());

            clock.advance(Duration.ofSeconds(10));
            assertThat(cache.isActive(banned.userId())).isFalse();
            verify(userClient, times(3)).fetchById(banned.userId());
        }

        @Test
        void whenUserServiceComesBack_theRealStateReplacesTheLastKnownOne() {
            UserData sansarOne = data.sansarOne();
            when(userClient.fetchById(sansarOne.userId()))
                    .thenReturn(sansarOne)
                    .thenThrow(new ResourceAccessException("down"))
                    .thenReturn(inState(sansarOne, "BANNED"));

            assertThat(cache.isActive(sansarOne.userId())).isTrue();
            clock.advance(TTL);
            assertThat(cache.isActive(sansarOne.userId())).as("outage: last-known ACTIVE").isTrue();
            clock.advance(TTL);

            assertThat(cache.isActive(sansarOne.userId())).as("recovered: the ban now applies").isFalse();
        }

        @Test
        void aDeletedUser_isNotAnOutage_andIsNeverTreatedAsLastKnownActive() {
            UserData sansarOne = data.sansarOne();
            when(userClient.fetchById(sansarOne.userId())).thenReturn(sansarOne, (UserData) null);

            assertThat(cache.isActive(sansarOne.userId())).isTrue();
            clock.advance(TTL);

            assertThat(cache.isActive(sansarOne.userId())).isFalse();
        }
    }

    @Nested
    class RecordedByLogin {

        @Test
        void aRecordedActiveState_isServed_withoutAskingUserService() {
            cache.record(data.sansarOne().userId(), true);

            assertThat(cache.isActive(data.sansarOne().userId())).isTrue();
            verifyNoInteractions(userClient);
        }

        @Test
        void aRecordedActiveState_replacesACachedBan_atOnce_soARestoredUserIsNotLockedOut() {
            UserData banned = data.bannedUser();
            when(userClient.fetchById(banned.userId())).thenReturn(banned);
            assertThat(cache.isActive(banned.userId())).isFalse();

            cache.record(banned.userId(), true);

            assertThat(cache.isActive(banned.userId())).isTrue();
            verify(userClient, times(1)).fetchById(banned.userId());
        }

        @Test
        void aRecordedBlockedState_replacesACachedActive_atOnce() {
            UserData sansarOne = data.sansarOne();
            when(userClient.fetchById(sansarOne.userId())).thenReturn(sansarOne);
            assertThat(cache.isActive(sansarOne.userId())).isTrue();

            cache.record(sansarOne.userId(), false);

            assertThat(cache.isActive(sansarOne.userId())).isFalse();
        }

        @Test
        void aRecordedState_expiresAfterTheTtl_likeAnyOther_soALaterBanStillTakesEffect() {
            UserData sansarOne = data.sansarOne();
            when(userClient.fetchById(sansarOne.userId())).thenReturn(inState(sansarOne, "BANNED"));
            cache.record(sansarOne.userId(), true);

            clock.advance(TTL.minusMillis(1));
            assertThat(cache.isActive(sansarOne.userId())).isTrue();
            clock.advance(Duration.ofMillis(1));

            assertThat(cache.isActive(sansarOne.userId())).isFalse();
        }

        @Test
        void aLoginThatLandsWhileALookupIsInFlight_isNotOverwrittenByTheOlderAnswer() {
            UserData sansarOne = data.sansarOne();
            when(userClient.fetchById(sansarOne.userId())).thenAnswer(invocation -> {
                cache.record(sansarOne.userId(), true);
                return inState(sansarOne, "BANNED");
            });

            assertThat(cache.isActive(sansarOne.userId())).isTrue();
            assertThat(cache.isActive(sansarOne.userId())).isTrue();
            verify(userClient, times(1)).fetchById(sansarOne.userId());
        }

        @Test
        void aRecordedState_survivesAnOutage_asTheLastKnownState() {
            UserData sansarOne = data.sansarOne();
            when(userClient.fetchById(sansarOne.userId())).thenThrow(new ResourceAccessException("down"));
            cache.record(sansarOne.userId(), false);

            clock.advance(TTL);

            assertThat(cache.isActive(sansarOne.userId())).isFalse();
        }
    }

    @Nested
    class WhenTheClockStepsBackwards {

        @Test
        void theEntryIsTreatedAsExpired_soABanIsNotHiddenBehindAStaleActive() {
            UserData sansarOne = data.sansarOne();
            when(userClient.fetchById(sansarOne.userId())).thenReturn(sansarOne, inState(sansarOne, "BANNED"));
            assertThat(cache.isActive(sansarOne.userId())).isTrue();

            clock.advance(Duration.ofMinutes(-10));

            assertThat(cache.isActive(sansarOne.userId())).isFalse();
            verify(userClient, times(2)).fetchById(sansarOne.userId());
        }

        @Test
        void afterTheStep_theRefreshedEntry_livesOneNormalTtl() {
            UserData sansarOne = data.sansarOne();
            when(userClient.fetchById(sansarOne.userId())).thenReturn(sansarOne);
            cache.isActive(sansarOne.userId());
            clock.advance(Duration.ofMinutes(-10));
            cache.isActive(sansarOne.userId());

            clock.advance(TTL.minusMillis(1));
            cache.isActive(sansarOne.userId());
            verify(userClient, times(2)).fetchById(sansarOne.userId());

            clock.advance(Duration.ofMillis(1));
            cache.isActive(sansarOne.userId());
            verify(userClient, times(3)).fetchById(sansarOne.userId());
        }
    }

}
