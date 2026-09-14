package com.studentfinancetracker.systemService.Service;

import com.studentfinancetracker.systemService.Model.SystemEvent;
import com.studentfinancetracker.systemService.Repository.SystemEventRepository;
import com.studentfinancetracker.systemService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.dao.DataAccessResourceFailureException;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Tests SystemEventService against a mocked SystemEventRepository.
 *
 * Flow:
 *   1. Recording: an event is saved with every field and the current time, an event with no user id
 *      is saved with a null id, and if the save fails the retention check never runs.
 *   2. Retention: the table is capped so a flood of events cannot grow it forever. At or under
 *      10,000 rows nothing is trimmed; above that, the table is trimmed once to the newest 9,000.
 *      The new event is saved before counting, so it is included in the trim.
 *   3. Reading: listRecent returns the result of the newest-200 query unchanged, never an unbounded
 *      read, and uses the query that breaks same-second ties by id.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - occurred_at has whole-second precision, so the id tiebreak is what keeps the feed in one
 *     order on every load.
 */
@ExtendWith(MockitoExtension.class)
class SystemEventServiceTest {

    @Mock
    private SystemEventRepository systemEventRepository;

    private SystemEventService systemEventService;
    private TestData.Events events;

    @BeforeEach
    void setUp() {
        TestData.createSystemData();
        events = TestData.getSystemData().events();
        systemEventService = new SystemEventService(systemEventRepository);
    }

    private void saveReturnsWhatItWasGiven() {
        when(systemEventRepository.save(any(SystemEvent.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private SystemEvent recordLike(SystemEvent event) {
        return systemEventService.record(event.getEventType(), event.getActorUserId(),
                event.getActorUsername(), event.getMessage());
    }

    @Nested
    class Recording {

        @Test
        void event_isSaved_withEveryField_andATimestampOfNow() {
            SystemEvent banned = events.userBanned();
            saveReturnsWhatItWasGiven();
            when(systemEventRepository.count()).thenReturn(1L);
            Instant before = Instant.now();

            SystemEvent result = recordLike(banned);

            ArgumentCaptor<SystemEvent> saved = ArgumentCaptor.forClass(SystemEvent.class);
            verify(systemEventRepository, times(1)).save(saved.capture());
            assertThat(saved.getValue().getEventType()).isEqualTo(banned.getEventType());
            assertThat(saved.getValue().getActorUserId()).isEqualTo(banned.getActorUserId());
            assertThat(saved.getValue().getActorUsername()).isEqualTo(banned.getActorUsername());
            assertThat(saved.getValue().getMessage()).isEqualTo(banned.getMessage());
            assertThat(saved.getValue().getOccurredAt()).isBetween(before, Instant.now());
            assertThat(result).isSameAs(saved.getValue());
        }

        @Test
        void eventWithNoUserId_isSaved_withANullId() {
            saveReturnsWhatItWasGiven();
            when(systemEventRepository.count()).thenReturn(1L);

            SystemEvent result = recordLike(events.loginFailed());

            assertThat(result.getActorUserId()).isNull();
            assertThat(result.getActorUsername()).isEqualTo(events.loginFailed().getActorUsername());
        }

        @Test
        void saveFails_retentionIsNeverChecked() {
            when(systemEventRepository.save(any(SystemEvent.class))).thenThrow(new DataAccessResourceFailureException("db down"));

            assertThatThrownBy(() -> recordLike(events.userBanned())).isInstanceOf(DataAccessResourceFailureException.class);

            verify(systemEventRepository, never()).count();
            verify(systemEventRepository, never()).trimToNewest(anyLong());
        }
    }

    @Nested
    class Retention {

        @ParameterizedTest
        @ValueSource(longs = {1L, 9_000L, 9_999L, 10_000L})
        void atOrUnderTheCeiling_nothingIsTrimmed(long rowsAfterInsert) {
            saveReturnsWhatItWasGiven();
            when(systemEventRepository.count()).thenReturn(rowsAfterInsert);

            recordLike(events.userBanned());

            verify(systemEventRepository, never()).trimToNewest(anyLong());
        }

        @ParameterizedTest
        @ValueSource(longs = {10_001L, 12_345L, 50_000L})
        void overTheCeiling_trimsOnceDownToTheNewest9000(long rowsAfterInsert) {
            saveReturnsWhatItWasGiven();
            when(systemEventRepository.count()).thenReturn(rowsAfterInsert);

            recordLike(events.userBanned());

            verify(systemEventRepository, times(1)).trimToNewest(9_000L);
        }

        @Test
        void theNewEvent_isSavedBeforeCounting_soItIsIncludedInTheTrim() {
            saveReturnsWhatItWasGiven();
            when(systemEventRepository.count()).thenReturn(10_001L);

            recordLike(events.userBanned());

            InOrder order = inOrder(systemEventRepository);
            order.verify(systemEventRepository).save(any(SystemEvent.class));
            order.verify(systemEventRepository).count();
            order.verify(systemEventRepository).trimToNewest(9_000L);
        }
    }

    @Nested
    class Reading {

        @Test
        void listRecent_returnsTheNewest200Query_unchanged() {
            when(systemEventRepository.findTop200ByOrderByOccurredAtDescIdDesc()).thenReturn(events.newestFirst());

            assertThat(systemEventService.listRecent()).containsExactlyElementsOf(events.newestFirst());

            verify(systemEventRepository, never()).findAll();
        }

        @Test
        void listRecent_breaksSameSecondTiesById_soTheFeedOrderIsStable() {
            when(systemEventRepository.findTop200ByOrderByOccurredAtDescIdDesc()).thenReturn(events.newestFirst());

            systemEventService.listRecent();

            verify(systemEventRepository, times(1)).findTop200ByOrderByOccurredAtDescIdDesc();
        }
    }

}
