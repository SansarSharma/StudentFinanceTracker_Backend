package com.studentfinancetracker.transactionService.Service;

import com.studentfinancetracker.transactionService.Client.WorksheetClient;
import com.studentfinancetracker.transactionService.Enums.TransactionCategory;
import com.studentfinancetracker.transactionService.Enums.TransactionType;
import com.studentfinancetracker.transactionService.Exception.InvalidTransactionException;
import com.studentfinancetracker.transactionService.Exception.TransactionNotFoundException;
import com.studentfinancetracker.transactionService.Exception.WorksheetAccessException;
import com.studentfinancetracker.transactionService.Model.Transaction;
import com.studentfinancetracker.transactionService.Repository.TransactionRepository;
import com.studentfinancetracker.transactionService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static com.studentfinancetracker.transactionService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Tests TransactionService against a mocked TransactionRepository and WorksheetClient.
 *
 * Flow:
 *   1. PublicCreate: the owner creates a row in their worksheet and is stored as its owner; another
 *      user's worksheet and a missing worksheet are refused identically and nothing is saved; a
 *      null caller fails closed; a large owner id is matched by value; a worksheetService failure
 *      propagates; ownership is checked before the row is written; and create is not transactional.
 *   2. AmountEnvelope: create, update and createInternal accept every amount that fits
 *      DECIMAL(12,2) and reject every other one before any lookup or write.
 *   3. DateRange: create and update accept every date from 2000-01-01 to 2100-12-31, both ends
 *      included, and reject the rest before any lookup or write.
 *   4. OwnedAccess: get, update and delete. The owner's row is checked locally with no REST call; a
 *      row that is not the caller's and a missing row are both 404, look identical and are never
 *      touched; an update changes every editable field but never the worksheet or the owner.
 *   5. PublicListing: the list uses the query scoped to the caller, never the all-rows query;
 *      someone else's worksheet gives an empty list, not a 404; and the date order of the query is
 *      kept.
 *   6. InternalPath: createInternal uses the owner supplied by the calling service with no
 *      worksheet lookup and does not check the date range; listByWorksheetInternal returns every
 *      row of the worksheet with no owner filter, in date order.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - The helpers build every call from a transaction object's own values.
 *     sansarOnesTransactionsByDate lists SansarOne's rows in date order: rent (2026-01-01), lunch
 *     (2026-01-10), paycheck (2026-01-15).
 *   - create is not transactional because its ownership check is a loopback REST call whose handler
 *     needs a pooled connection of its own. Holding one across that call would let about ten
 *     concurrent creates use up the pool. The single save is atomic in the repository's own
 *     transaction.
 *   - The service checks the amount in long arithmetic. The request's @Digits does the same
 *     subtraction in int, which overflows for an exponent near 2^31 and lets the amount through.
 *   - The owner's row is checked locally because each row stores its owner's user id.
 *   - Listing someone else's worksheet is an empty list by design, so nothing about the other
 *     worksheet leaks.
 *   - The internal path trusts the calling service, which checked ownership at its own entry point.
 *     csvService, the only internal writer, validates dates before calling. If a database CHECK on
 *     transaction_date is ever added, the date-range test on createInternal should expect a
 *     rejection instead.
 *   - The CSV export relies on listByWorksheetInternal keeping the date order.
 */
@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private WorksheetClient worksheetClient;

    private TransactionService transactionService;
    private TestData.Transactions transactions;

    @BeforeEach
    void setUp() {
        TestData.createTransactions();
        transactions = TestData.getTransactions();
        transactionService = new TransactionService(transactionRepository, worksheetClient);
    }

    private Transaction createAs(Long callerId, Transaction values) {
        return createAs(callerId, values, values.getTransactionDate());
    }

    private Transaction createAs(Long callerId, Transaction values, LocalDate date) {
        return transactionService.create(values.getWorksheetId(), values.getCategory(), values.getType(),
                values.getAmount(), date, values.getDescription(), callerId);
    }

    private Transaction updateAs(Long callerId, Transaction target, Transaction values, LocalDate date) {
        return transactionService.update(target.getId(), values.getCategory(), values.getType(),
                values.getAmount(), date, values.getDescription(), callerId);
    }

    private void stubLookup(Transaction transaction) {
        when(transactionRepository.findById(transaction.getId())).thenReturn(
                TestData.existsInRepository(transaction) ? Optional.of(transaction) : Optional.empty());
    }

    private void saveReturnsWhatItWasGiven() {
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Transaction theSavedTransaction() {
        ArgumentCaptor<Transaction> saved = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository, times(1)).save(saved.capture());
        return saved.getValue();
    }

    private List<Transaction> sansarOnesTransactionsByDate() {
        return List.of(transactions.secondOwnedTransaction(), transactions.ownedTransaction(), transactions.gainTransaction());
    }

    @Nested
    @Tag("authz")
    class PublicCreate {

        @Test
        void owner_createsInTheirWorksheet_andIsStampedAsTheOwner() {
            Transaction values = transactions.ownedTransaction();
            when(worksheetClient.ownerOf(values.getWorksheetId())).thenReturn(SANSAR_ONE_ID);
            saveReturnsWhatItWasGiven();

            Transaction result = createAs(SANSAR_ONE_ID, values);

            Transaction saved = theSavedTransaction();
            assertThat(saved.getUserId()).isEqualTo(SANSAR_ONE_ID);
            assertThat(saved.getWorksheetId()).isEqualTo(values.getWorksheetId());
            assertThat(saved.getCategory()).isEqualTo(values.getCategory());
            assertThat(saved.getType()).isEqualTo(values.getType());
            assertThat(saved.getAmount()).isEqualByComparingTo(values.getAmount());
            assertThat(saved.getTransactionDate()).isEqualTo(values.getTransactionDate());
            assertThat(saved.getDescription()).isEqualTo(values.getDescription());
            assertThat(result).isSameAs(saved);
            verify(worksheetClient, times(1)).ownerOf(values.getWorksheetId());
        }

        @Test
        void sansarOne_cannotWriteIntoSansarTwosWorksheet() {
            Transaction intoSansarTwosWorksheet = transactions.otherUsersTransaction();
            when(worksheetClient.ownerOf(SANSAR_TWO_WORKSHEET_ID)).thenReturn(SANSAR_TWO_ID);

            assertThatThrownBy(() -> createAs(SANSAR_ONE_ID, intoSansarTwosWorksheet))
                    .isInstanceOf(WorksheetAccessException.class)
                    .hasMessage("Worksheet not found: " + SANSAR_TWO_WORKSHEET_ID);

            verify(transactionRepository, never()).save(any());
        }

        @Test
        void missingWorksheet_isRejected_andNothingIsSaved() {
            Transaction intoMissingWorksheet = transactions.missingTransaction();
            when(worksheetClient.ownerOf(MISSING_WORKSHEET_ID)).thenReturn(null);

            assertThatThrownBy(() -> createAs(SANSAR_ONE_ID, intoMissingWorksheet))
                    .isInstanceOf(WorksheetAccessException.class)
                    .hasMessage("Worksheet not found: " + MISSING_WORKSHEET_ID);

            verify(transactionRepository, never()).save(any());
        }

        @Test
        void notYourWorksheet_andMissingWorksheet_lookIdentical() {
            when(worksheetClient.ownerOf(SANSAR_TWO_WORKSHEET_ID)).thenReturn(SANSAR_TWO_ID);
            when(worksheetClient.ownerOf(MISSING_WORKSHEET_ID)).thenReturn(null);

            Throwable notYours = catchThrowable(() -> createAs(SANSAR_ONE_ID, transactions.otherUsersTransaction()));
            Throwable notThere = catchThrowable(() -> createAs(SANSAR_ONE_ID, transactions.missingTransaction()));

            assertThat(notYours).isExactlyInstanceOf(WorksheetAccessException.class);
            assertThat(notThere).isExactlyInstanceOf(WorksheetAccessException.class);
            assertThat(notYours.getMessage()).isEqualTo("Worksheet not found: " + SANSAR_TWO_WORKSHEET_ID);
            assertThat(notThere.getMessage()).isEqualTo("Worksheet not found: " + MISSING_WORKSHEET_ID);
        }

        @Test
        void nullCaller_isRejected_failsClosed() {
            Transaction values = transactions.ownedTransaction();
            when(worksheetClient.ownerOf(values.getWorksheetId())).thenReturn(SANSAR_ONE_ID);

            assertThatThrownBy(() -> createAs(null, values)).isInstanceOf(WorksheetAccessException.class);

            verify(transactionRepository, never()).save(any());
        }

        @Test
        void largeOwnerId_isMatchedByValue_notByReference() {
            Transaction values = transactions.largeOwnerTransaction();
            when(worksheetClient.ownerOf(LARGE_OWNER_WORKSHEET_ID)).thenReturn(values.getUserId());
            saveReturnsWhatItWasGiven();
            Long caller = Long.valueOf(LARGE_OWNER_ID.longValue());

            assertThat(caller).isNotSameAs(values.getUserId());
            createAs(caller, values);

            assertThat(theSavedTransaction().getUserId()).isEqualTo(LARGE_OWNER_ID);
        }

        @Test
        void worksheetServiceUnreachable_errorPropagates_andNothingIsSaved() {
            Transaction values = transactions.ownedTransaction();
            when(worksheetClient.ownerOf(values.getWorksheetId())).thenThrow(new ResourceAccessException("Read timed out"));

            assertThatThrownBy(() -> createAs(SANSAR_ONE_ID, values)).isInstanceOf(ResourceAccessException.class);

            verify(transactionRepository, never()).save(any());
        }

        @Test
        void ownershipIsVerified_beforeTheRowIsWritten() {
            Transaction values = transactions.ownedTransaction();
            when(worksheetClient.ownerOf(values.getWorksheetId())).thenReturn(SANSAR_ONE_ID);
            saveReturnsWhatItWasGiven();

            createAs(SANSAR_ONE_ID, values);

            InOrder order = inOrder(worksheetClient, transactionRepository);
            order.verify(worksheetClient).ownerOf(values.getWorksheetId());
            order.verify(transactionRepository).save(any(Transaction.class));
        }

        @Test
        void create_isNotTransactional_soNoDatabaseConnectionIsHeldDuringTheOwnershipCall() throws Exception {
            Method create = TransactionService.class.getMethod("create", Long.class, TransactionCategory.class,
                    TransactionType.class, BigDecimal.class, LocalDate.class, String.class, Long.class);

            assertThat(create.isAnnotationPresent(Transactional.class)).isFalse();
            assertThat(TransactionService.class.isAnnotationPresent(Transactional.class)).isFalse();
        }
    }

    @Nested
    class AmountEnvelope {

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#validAmounts")
        void create_acceptsEveryAmountInsideTheEnvelope(String amountText) {
            Transaction values = transactions.ownedTransaction();
            BigDecimal amount = new BigDecimal(amountText);
            when(worksheetClient.ownerOf(values.getWorksheetId())).thenReturn(SANSAR_ONE_ID);
            saveReturnsWhatItWasGiven();

            transactionService.create(values.getWorksheetId(), values.getCategory(), values.getType(),
                    amount, values.getTransactionDate(), values.getDescription(), SANSAR_ONE_ID);

            assertThat(theSavedTransaction().getAmount()).isEqualByComparingTo(amount);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#invalidAmounts")
        void create_rejectsAmountsOutsideTheEnvelope_beforeAnyLookupOrWrite(String amountText) {
            Transaction values = transactions.ownedTransaction();
            BigDecimal amount = new BigDecimal(amountText);

            assertThatThrownBy(() -> transactionService.create(values.getWorksheetId(), values.getCategory(),
                    values.getType(), amount, values.getTransactionDate(), values.getDescription(), SANSAR_ONE_ID))
                    .isInstanceOf(InvalidTransactionException.class)
                    .hasMessage("amount must have at most 10 integer digits and 2 decimal places");

            verifyNoInteractions(worksheetClient, transactionRepository);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#validAmounts")
        void update_acceptsEveryAmountInsideTheEnvelope(String amountText) {
            Transaction own = transactions.ownedTransaction();
            Transaction newValues = transactions.updatedValues();
            BigDecimal amount = new BigDecimal(amountText);
            stubLookup(own);
            when(transactionRepository.save(own)).thenReturn(own);

            transactionService.update(own.getId(), newValues.getCategory(), newValues.getType(),
                    amount, newValues.getTransactionDate(), newValues.getDescription(), SANSAR_ONE_ID);

            assertThat(own.getAmount()).isEqualByComparingTo(amount);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#invalidAmounts")
        void update_rejectsAmountsOutsideTheEnvelope_beforeTheTransactionIsEvenLoaded(String amountText) {
            Transaction own = transactions.ownedTransaction();
            Transaction newValues = transactions.updatedValues();
            BigDecimal originalAmount = own.getAmount();
            BigDecimal amount = new BigDecimal(amountText);

            assertThatThrownBy(() -> transactionService.update(own.getId(), newValues.getCategory(), newValues.getType(),
                    amount, newValues.getTransactionDate(), newValues.getDescription(), SANSAR_ONE_ID))
                    .isInstanceOf(InvalidTransactionException.class);

            verifyNoInteractions(transactionRepository);
            assertThat(own.getAmount()).isEqualByComparingTo(originalAmount);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#invalidAmounts")
        void createInternal_alsoRejectsAmountsOutsideTheEnvelope_theInternalRequestHasTheSameGap(String amountText) {
            Transaction values = transactions.ownedTransaction();
            BigDecimal amount = new BigDecimal(amountText);

            assertThatThrownBy(() -> transactionService.createInternal(values.getWorksheetId(), SANSAR_ONE_ID,
                    values.getCategory(), values.getType(), amount, values.getTransactionDate(), values.getDescription()))
                    .isInstanceOf(InvalidTransactionException.class);

            verifyNoInteractions(transactionRepository, worksheetClient);
        }
    }

    @Nested
    class DateRange {

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#validDates")
        void create_acceptsEveryDateInsideTheRange_includingBothEnds(LocalDate date) {
            Transaction values = transactions.ownedTransaction();
            when(worksheetClient.ownerOf(values.getWorksheetId())).thenReturn(SANSAR_ONE_ID);
            saveReturnsWhatItWasGiven();

            createAs(SANSAR_ONE_ID, values, date);

            assertThat(theSavedTransaction().getTransactionDate()).isEqualTo(date);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#invalidDates")
        void create_rejectsDatesOutsideTheRange_beforeAnyLookupOrWrite(LocalDate date) {
            Transaction values = transactions.ownedTransaction();

            assertThatThrownBy(() -> createAs(SANSAR_ONE_ID, values, date))
                    .isInstanceOf(InvalidTransactionException.class)
                    .hasMessageContaining(MIN_DATE.toString())
                    .hasMessageContaining(MAX_DATE.toString());

            verifyNoInteractions(worksheetClient, transactionRepository);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#validDates")
        void update_acceptsEveryDateInsideTheRange(LocalDate date) {
            Transaction own = transactions.ownedTransaction();
            stubLookup(own);
            when(transactionRepository.save(own)).thenReturn(own);

            updateAs(SANSAR_ONE_ID, own, transactions.updatedValues(), date);

            assertThat(own.getTransactionDate()).isEqualTo(date);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#invalidDates")
        void update_rejectsDatesOutsideTheRange_beforeTheTransactionIsEvenLoaded(LocalDate date) {
            Transaction own = transactions.ownedTransaction();

            assertThatThrownBy(() -> updateAs(SANSAR_ONE_ID, own, transactions.updatedValues(), date))
                    .isInstanceOf(InvalidTransactionException.class);

            verifyNoInteractions(transactionRepository);
        }
    }

    @Nested
    @Tag("authz")
    class OwnedAccess {

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#sansarOnesTransactions")
        void owner_getsTheirTransaction_withALocalCheck_noRestCall(Transaction own) {
            stubLookup(own);

            assertThat(transactionService.getOwned(own.getId(), SANSAR_ONE_ID)).isSameAs(own);

            verifyNoInteractions(worksheetClient);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#notYoursOrMissing")
        void notYoursOrMissing_isNotFound_neverForbidden(Transaction unreachable) {
            stubLookup(unreachable);

            assertThatThrownBy(() -> transactionService.getOwned(unreachable.getId(), SANSAR_ONE_ID))
                    .isInstanceOf(TransactionNotFoundException.class)
                    .hasMessage("Transaction not found: " + unreachable.getId());
        }

        @Test
        void notYours_andMissing_lookIdentical_soExistenceIsNotLeaked() {
            Transaction sansarTwos = transactions.otherUsersTransaction();
            Transaction missing = transactions.missingTransaction();
            stubLookup(sansarTwos);
            stubLookup(missing);

            Throwable notYours = catchThrowable(() -> transactionService.getOwned(sansarTwos.getId(), SANSAR_ONE_ID));
            Throwable notThere = catchThrowable(() -> transactionService.getOwned(missing.getId(), SANSAR_ONE_ID));

            assertThat(notYours).isExactlyInstanceOf(TransactionNotFoundException.class);
            assertThat(notThere).isExactlyInstanceOf(TransactionNotFoundException.class);
            assertThat(notYours.getMessage()).isEqualTo("Transaction not found: " + sansarTwos.getId());
            assertThat(notThere.getMessage()).isEqualTo("Transaction not found: " + missing.getId());
        }

        @Test
        void ownershipIsSymmetric_sansarTwoCannotReachSansarOnesTransaction() {
            Transaction sansarOnes = transactions.ownedTransaction();
            stubLookup(sansarOnes);

            assertThatThrownBy(() -> transactionService.getOwned(sansarOnes.getId(), SANSAR_TWO_ID))
                    .isInstanceOf(TransactionNotFoundException.class);
        }

        @Test
        void nullCaller_isRejected_failsClosed() {
            Transaction sansarOnes = transactions.ownedTransaction();
            stubLookup(sansarOnes);

            assertThatThrownBy(() -> transactionService.getOwned(sansarOnes.getId(), null))
                    .isInstanceOf(TransactionNotFoundException.class);
        }

        @Test
        void largeOwnerId_isMatchedByValue_notByReference() {
            Transaction large = transactions.largeOwnerTransaction();
            stubLookup(large);
            Long caller = Long.valueOf(LARGE_OWNER_ID.longValue());

            assertThat(caller).isNotSameAs(large.getUserId());
            assertThat(transactionService.getOwned(large.getId(), caller)).isSameAs(large);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#sansarOnesTransactions")
        void owner_canUpdate_everyEditableField_butNeverTheWorksheetOrOwner(Transaction own) {
            Transaction newValues = transactions.updatedValues();
            Long originalWorksheet = own.getWorksheetId();
            Long originalOwner = own.getUserId();
            stubLookup(own);
            when(transactionRepository.save(own)).thenReturn(own);

            Transaction result = updateAs(SANSAR_ONE_ID, own, newValues, newValues.getTransactionDate());

            assertThat(result.getCategory()).isEqualTo(newValues.getCategory());
            assertThat(result.getType()).isEqualTo(newValues.getType());
            assertThat(result.getAmount()).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(result.getTransactionDate()).isEqualTo(newValues.getTransactionDate());
            assertThat(result.getDescription()).isNull();
            assertThat(result.getWorksheetId()).isEqualTo(originalWorksheet);
            assertThat(result.getUserId()).isEqualTo(originalOwner);
            verify(transactionRepository, times(1)).save(own);
            verifyNoInteractions(worksheetClient);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#notYoursOrMissing")
        void notYoursOrMissing_cannotBeUpdated_andIsNeverTouched(Transaction unreachable) {
            Transaction newValues = transactions.updatedValues();
            TransactionCategory originalCategory = unreachable.getCategory();
            TransactionType originalType = unreachable.getType();
            BigDecimal originalAmount = unreachable.getAmount();
            String originalDescription = unreachable.getDescription();
            stubLookup(unreachable);

            assertThatThrownBy(() -> updateAs(SANSAR_ONE_ID, unreachable, newValues, newValues.getTransactionDate()))
                    .isInstanceOf(TransactionNotFoundException.class);

            verify(transactionRepository, never()).save(any());
            assertThat(unreachable.getCategory()).isEqualTo(originalCategory);
            assertThat(unreachable.getType()).isEqualTo(originalType);
            assertThat(unreachable.getAmount()).isEqualByComparingTo(originalAmount);
            assertThat(unreachable.getDescription()).isEqualTo(originalDescription);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#sansarOnesTransactions")
        void owner_canDeleteTheirTransaction(Transaction own) {
            stubLookup(own);

            transactionService.delete(own.getId(), SANSAR_ONE_ID);

            verify(transactionRepository, times(1)).deleteById(own.getId());
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.transactionService.TestData#notYoursOrMissing")
        void notYoursOrMissing_cannotBeDeleted_andNothingIsDeleted(Transaction unreachable) {
            stubLookup(unreachable);

            assertThatThrownBy(() -> transactionService.delete(unreachable.getId(), SANSAR_ONE_ID))
                    .isInstanceOf(TransactionNotFoundException.class);

            verify(transactionRepository, never()).deleteById(anyLong());
            verify(transactionRepository, never()).delete(any());
        }
    }

    @Nested
    @Tag("authz")
    class PublicListing {

        @Test
        void list_returnsOnlyTheCallersRows_viaTheScopedQuery() {
            when(transactionRepository.findByWorksheetIdAndUserIdOrderByTransactionDateAscIdAsc(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID))
                    .thenReturn(transactions.sansarOnesTransactions());

            List<Transaction> result = transactionService.listByWorksheet(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID);

            assertThat(result).containsExactlyElementsOf(transactions.sansarOnesTransactions());
            assertThat(result).allMatch(transaction -> transaction.getUserId().equals(SANSAR_ONE_ID));
            verify(transactionRepository, never()).findByWorksheetIdOrderByTransactionDateAscIdAsc(anyLong());
        }

        @Test
        void listingSomeoneElsesWorksheet_returnsEmpty_neverTheirRows() {
            when(transactionRepository.findByWorksheetIdAndUserIdOrderByTransactionDateAscIdAsc(SANSAR_TWO_WORKSHEET_ID, SANSAR_ONE_ID))
                    .thenReturn(List.of());

            assertThat(transactionService.listByWorksheet(SANSAR_TWO_WORKSHEET_ID, SANSAR_ONE_ID)).isEmpty();

            verify(transactionRepository, never()).findByWorksheetIdOrderByTransactionDateAscIdAsc(anyLong());
        }

        @Test
        void list_keepsTheDateOrderTheQueryReturns_theFrontendNeverSorts() {
            List<Transaction> byDate = sansarOnesTransactionsByDate();
            when(transactionRepository.findByWorksheetIdAndUserIdOrderByTransactionDateAscIdAsc(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID))
                    .thenReturn(byDate);

            assertThat(transactionService.listByWorksheet(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID)).containsExactlyElementsOf(byDate);
        }
    }

    @Nested
    class InternalPath {

        @Test
        void createInternal_usesTheSuppliedOwner_withNoWorksheetLookup() {
            Transaction values = transactions.ownedTransaction();
            saveReturnsWhatItWasGiven();

            transactionService.createInternal(values.getWorksheetId(), SANSAR_ONE_ID, values.getCategory(),
                    values.getType(), values.getAmount(), values.getTransactionDate(), values.getDescription());

            assertThat(theSavedTransaction().getUserId()).isEqualTo(SANSAR_ONE_ID);
            verifyNoInteractions(worksheetClient);
        }

        @Test
        void createInternal_doesNotCheckTheDateRange_documentedTrust() {
            Transaction values = transactions.ownedTransaction();
            LocalDate outOfRange = MIN_DATE.minusDays(1);
            saveReturnsWhatItWasGiven();

            transactionService.createInternal(values.getWorksheetId(), SANSAR_ONE_ID, values.getCategory(),
                    values.getType(), values.getAmount(), outOfRange, values.getDescription());

            assertThat(theSavedTransaction().getTransactionDate()).isEqualTo(outOfRange);
        }

        @Test
        void listInternal_returnsEveryRowOfTheWorksheet_withNoOwnerFilter() {
            when(transactionRepository.findByWorksheetIdOrderByTransactionDateAscIdAsc(SANSAR_ONE_WORKSHEET_ID))
                    .thenReturn(transactions.sansarOnesTransactions());

            assertThat(transactionService.listByWorksheetInternal(SANSAR_ONE_WORKSHEET_ID))
                    .containsExactlyElementsOf(transactions.sansarOnesTransactions());

            verify(transactionRepository, never()).findByWorksheetIdAndUserIdOrderByTransactionDateAscIdAsc(anyLong(), anyLong());
            verifyNoInteractions(worksheetClient);
        }

        @Test
        void listInternal_keepsTheDateOrder_whichTheCsvExportReliesOn() {
            List<Transaction> byDate = sansarOnesTransactionsByDate();
            when(transactionRepository.findByWorksheetIdOrderByTransactionDateAscIdAsc(SANSAR_ONE_WORKSHEET_ID))
                    .thenReturn(byDate);

            assertThat(transactionService.listByWorksheetInternal(SANSAR_ONE_WORKSHEET_ID)).containsExactlyElementsOf(byDate);
        }
    }

}
