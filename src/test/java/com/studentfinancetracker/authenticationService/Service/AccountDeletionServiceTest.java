package com.studentfinancetracker.authenticationService.Service;

import com.studentfinancetracker.authenticationService.Client.Csv.CsvClient;
import com.studentfinancetracker.authenticationService.Client.Event.EventClient;
import com.studentfinancetracker.authenticationService.Client.User.UserClient;
import com.studentfinancetracker.authenticationService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.authenticationService.Exception.IncorrectPasswordException;
import com.studentfinancetracker.authenticationService.TestData;
import com.studentfinancetracker.testSupportService.MutableClock;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;

import java.lang.reflect.Method;

import static com.studentfinancetracker.authenticationService.TestData.RAW_PASSWORD;
import static com.studentfinancetracker.authenticationService.TestData.SANSAR_ONE_ID;
import static com.studentfinancetracker.authenticationService.TestData.WRONG_PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Tests AccountDeletionService with every service it calls mocked: the order of steps 2 to 8, what
 * happens when each one fails, and that the only id ever used is the one from the caller's token.
 *
 * Flow:
 *   1. Password: a wrong password is a 400 and nothing is purged, marked, cached or audited.
 *   2. Success: steps 2 to 8 run in order for the caller's id only; the cache records the user as
 *      not active, so the user's other sessions are refused at once.
 *   3. Failures: a failure in steps 2 to 5 stops the deletion before the account is marked, and the
 *      account stays ACTIVE; a failure in the second purge still succeeds and logs the residual.
 *
 * Uses: TestData, MutableClock.
 *
 * Notes:
 *   - Step 1, the rate limit, and the 72-byte check run in AuthController and are tested in
 *     AuthControllerTest; the bucket numbers are tested in AuthRateLimitGuardTest.
 *   - The second purge is there to catch rows another session created while the first purge and
 *     the mark ran. Its failure cannot be returned to the caller, because the account is already
 *     deleted and locked out; it is logged as a warning with the user id instead.
 *   - The residual warning is read from the service's own logger through a logback ListAppender.
 */
@ExtendWith(MockitoExtension.class)
@Tag("authz")
class AccountDeletionServiceTest {

    @Mock
    private UserClient userClient;

    @Mock
    private CsvClient csvClient;

    @Mock
    private WorksheetClient worksheetClient;

    @Mock
    private AccountStateCache accountStateCache;

    @Mock
    private EventClient eventClient;

    private MutableClock clock;
    private AccountDeletionService service;
    private TestData.AuthData data;
    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void setUp() {
        TestData.createAuthData();
        data = TestData.getAuthData();
        clock = new MutableClock();
        service = new AccountDeletionService(userClient, csvClient, worksheetClient, accountStateCache, eventClient);

        logs = new ListAppender<>();
        logs.start();
        ((Logger) LoggerFactory.getLogger(AccountDeletionService.class)).addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(AccountDeletionService.class)).detachAppender(logs);
    }

    private void passwordIsRight() {
        when(userClient.checkPassword(SANSAR_ONE_ID, RAW_PASSWORD)).thenReturn(data.sansarOne());
    }

    private void passwordIsWrong() {
        when(userClient.checkPassword(SANSAR_ONE_ID, WRONG_PASSWORD)).thenThrow(new IncorrectPasswordException());
    }

    private void verifyNothingWasDeleted() {
        verify(csvClient, never()).purgeStoredByUser(anyLong());
        verify(worksheetClient, never()).purgeByUser(anyLong());
        verify(userClient, never()).markDeleted(anyLong());
        verify(accountStateCache, never()).record(anyLong(), anyBoolean());
        verify(eventClient, never()).record(anyString(), any(), any(), anyString());
    }

    @Nested
    class Password {

        @Test
        void aWrongPassword_isRefused_andNothingIsPurgedMarkedCachedOrAudited() {
            passwordIsWrong();

            assertThatThrownBy(() -> service.deleteAccount(SANSAR_ONE_ID, WRONG_PASSWORD))
                    .isInstanceOf(IncorrectPasswordException.class)
                    .hasMessage("Password is incorrect");

            verifyNothingWasDeleted();
        }
    }

    @Nested
    class Success {

        @Test
        void stepsTwoToEight_runInOrder_forTheCallersIdOnly() {
            passwordIsRight();
            when(userClient.markDeleted(SANSAR_ONE_ID)).thenReturn(data.deletedSansarOne());

            service.deleteAccount(SANSAR_ONE_ID, RAW_PASSWORD);

            InOrder order = inOrder(userClient, csvClient, worksheetClient, accountStateCache, eventClient);
            order.verify(userClient).checkPassword(SANSAR_ONE_ID, RAW_PASSWORD);
            order.verify(csvClient).purgeStoredByUser(SANSAR_ONE_ID);
            order.verify(worksheetClient).purgeByUser(SANSAR_ONE_ID);
            order.verify(userClient).markDeleted(SANSAR_ONE_ID);
            order.verify(accountStateCache).record(SANSAR_ONE_ID, false);
            order.verify(csvClient).purgeStoredByUser(SANSAR_ONE_ID);
            order.verify(worksheetClient).purgeByUser(SANSAR_ONE_ID);
            order.verify(eventClient).record("USER_DELETED", SANSAR_ONE_ID, data.sansarOne().username(),
                    "account deleted by user");
            verifyNoMoreInteractions(userClient, csvClient, worksheetClient, accountStateCache, eventClient);
        }

        @Test
        void theAuditRecord_keepsTheOriginalUsername_notTheTombstoneName() {
            passwordIsRight();
            when(userClient.markDeleted(SANSAR_ONE_ID)).thenReturn(data.deletedSansarOne());

            service.deleteAccount(SANSAR_ONE_ID, RAW_PASSWORD);

            verify(eventClient).record("USER_DELETED", SANSAR_ONE_ID, "sansarone", "account deleted by user");
            verify(eventClient, never()).record(anyString(), any(), eq(data.deletedSansarOne().username()), anyString());
        }

        @Test
        void theUsersOtherSessions_areRefusedAtOnce_withoutWaitingForTheCacheToExpire() {
            AccountStateCache realCache = new AccountStateCache(userClient, clock);
            AccountDeletionService withRealCache = new AccountDeletionService(userClient, csvClient, worksheetClient,
                    realCache, eventClient);
            realCache.record(SANSAR_ONE_ID, true);
            passwordIsRight();

            withRealCache.deleteAccount(SANSAR_ONE_ID, RAW_PASSWORD);

            assertThat(realCache.isActive(SANSAR_ONE_ID)).isFalse();
            verify(userClient, never()).fetchById(anyLong());
        }

        @Test
        void isNotTransactional_soNoDatabaseConnectionIsHeldAcrossTheServiceCalls() throws Exception {
            Method deleteAccount = AccountDeletionService.class.getMethod("deleteAccount", Long.class, String.class);

            assertThat(deleteAccount.isAnnotationPresent(Transactional.class))
                    .isFalse();
            assertThat(AccountDeletionService.class
                    .isAnnotationPresent(Transactional.class)).isFalse();
        }
    }

    @Nested
    class Failures {

        @Test
        void passwordCheckUnreachable_stopsEverything() {
            when(userClient.checkPassword(SANSAR_ONE_ID, RAW_PASSWORD)).thenThrow(new ResourceAccessException("down"));

            assertThatThrownBy(() -> service.deleteAccount(SANSAR_ONE_ID, RAW_PASSWORD))
                    .isInstanceOf(ResourceAccessException.class);

            verifyNothingWasDeleted();
        }

        @Test
        void csvPurgeFails_beforeTheMark_theErrorIsReturned_andTheAccountIsNeverMarked() {
            passwordIsRight();
            when(csvClient.purgeStoredByUser(SANSAR_ONE_ID)).thenThrow(new ResourceAccessException("down"));

            assertThatThrownBy(() -> service.deleteAccount(SANSAR_ONE_ID, RAW_PASSWORD))
                    .isInstanceOf(ResourceAccessException.class);

            verify(worksheetClient, never()).purgeByUser(anyLong());
            verify(userClient, never()).markDeleted(anyLong());
            verify(accountStateCache, never()).record(anyLong(), anyBoolean());
            verify(eventClient, never()).record(anyString(), any(), any(), anyString());
        }

        @Test
        void worksheetPurgeFails_beforeTheMark_theErrorIsReturned_andTheAccountIsNeverMarked() {
            passwordIsRight();
            when(worksheetClient.purgeByUser(SANSAR_ONE_ID)).thenThrow(new ResourceAccessException("down"));

            assertThatThrownBy(() -> service.deleteAccount(SANSAR_ONE_ID, RAW_PASSWORD))
                    .isInstanceOf(ResourceAccessException.class);

            verify(userClient, never()).markDeleted(anyLong());
            verify(accountStateCache, never()).record(anyLong(), anyBoolean());
            verify(eventClient, never()).record(anyString(), any(), any(), anyString());
        }

        @Test
        void markFails_theErrorIsReturned_andTheUserIsNotLockedOut_soARetryCanFinishTheJob() {
            passwordIsRight();
            when(userClient.markDeleted(SANSAR_ONE_ID)).thenThrow(new ResourceAccessException("down"));

            assertThatThrownBy(() -> service.deleteAccount(SANSAR_ONE_ID, RAW_PASSWORD))
                    .isInstanceOf(ResourceAccessException.class);

            verify(csvClient, times(1)).purgeStoredByUser(SANSAR_ONE_ID);
            verify(worksheetClient, times(1)).purgeByUser(SANSAR_ONE_ID);
            verify(accountStateCache, never()).record(anyLong(), anyBoolean());
            verify(eventClient, never()).record(anyString(), any(), any(), anyString());
        }

        @Test
        void secondPurgeFails_afterTheMark_theDeletionStillSucceeds_andTheResidualIsLogged() {
            passwordIsRight();
            when(userClient.markDeleted(SANSAR_ONE_ID)).thenReturn(data.deletedSansarOne());
            when(worksheetClient.purgeByUser(SANSAR_ONE_ID)).thenReturn(2).thenThrow(new ResourceAccessException("down"));

            assertThatCode(() -> service.deleteAccount(SANSAR_ONE_ID, RAW_PASSWORD)).doesNotThrowAnyException();

            verify(accountStateCache).record(SANSAR_ONE_ID, false);
            verify(eventClient).record("USER_DELETED", SANSAR_ONE_ID, data.sansarOne().username(), "account deleted by user");
            assertThat(logs.list).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getFormattedMessage()).contains("userId=" + SANSAR_ONE_ID).contains("second purge failed");
            });
        }
    }

}
