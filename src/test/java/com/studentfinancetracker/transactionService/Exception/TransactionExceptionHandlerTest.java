package com.studentfinancetracker.transactionService.Exception;

import com.studentfinancetracker.transactionService.Model.Transaction;
import com.studentfinancetracker.transactionService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import static com.studentfinancetracker.transactionService.TestData.SANSAR_TWO_WORKSHEET_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests TransactionExceptionHandler: each exception maps to its documented status with a clean
 * ErrorResponse body. A missing transaction and a worksheet that is not the caller's or does not
 * exist are 404, never 403; a date out of range, a validation failure, a malformed body, a
 * non-numeric path id, a missing worksheetId and a database constraint violation are 400; an
 * unreachable worksheetService is 503; a wrong content type is 415 and a wrong method is 405; a
 * ResponseStatusException keeps its status and reason (a generic message when it has none); and
 * anything else is a 500 that never returns the internal message.
 *
 * Notes:
 *   - The database constraint case is also where the composite foreign key lands if a row's user_id
 *     ever disagreed with its worksheet's owner.
 */
class TransactionExceptionHandlerTest {

    private final TransactionExceptionHandler handler = new TransactionExceptionHandler();
    private TestData.Transactions transactions;

    @BeforeEach
    void setUp() {
        TestData.createTransactions();
        transactions = TestData.getTransactions();
    }

    private static void assertError(ResponseEntity<ErrorResponse> response, int status, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(status);
        assertThat(response.getBody().message()).isEqualTo(message);
    }

    @Test
    void transactionNotFound_is404() {
        Transaction missing = transactions.missingTransaction();
        assertError(handler.handle(new TransactionNotFoundException(missing.getId())),
                404, "Transaction not found: " + missing.getId());
    }

    @Test
    void worksheetNotYoursOrMissing_is404_neverForbidden() {
        assertError(handler.handle(new WorksheetAccessException(SANSAR_TWO_WORKSHEET_ID)),
                404, "Worksheet not found: " + SANSAR_TWO_WORKSHEET_ID);
    }

    @Test
    void dateOutOfRange_is400_withTheRuleMessage() {
        String rule = "transactionDate must be between 2000-01-01 and 2100-12-31";
        assertError(handler.handle(new InvalidTransactionException(rule)), 400, rule);
    }

    @Test
    void validationFailure_is400_withFieldDetails() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "transactionRequest");
        bindingResult.addError(new FieldError("transactionRequest", "amount", "must be greater than or equal to 0.00"));
        MethodArgumentNotValidException exception = mock(MethodArgumentNotValidException.class);
        when(exception.getBindingResult()).thenReturn(bindingResult);

        ResponseEntity<ErrorResponse> response = handler.handle(exception);

        assertError(response, 400, "Validation failed");
        assertThat(response.getBody().details()).containsExactly("amount: must be greater than or equal to 0.00");
    }

    @Test
    void malformedBody_is400() {
        assertError(handler.handle(mock(HttpMessageNotReadableException.class)), 400, "Malformed or missing request body");
    }

    @Test
    void nonNumericPathId_is400() {
        MethodArgumentTypeMismatchException exception = mock(MethodArgumentTypeMismatchException.class);
        when(exception.getName()).thenReturn("id");

        assertError(handler.handle(exception), 400, "Invalid parameter: id");
    }

    @Test
    void missingWorksheetIdOnList_is400() {
        assertError(handler.handle(new MissingServletRequestParameterException("worksheetId", "Long")),
                400, "Missing required parameter: worksheetId");
    }

    @Test
    void databaseConstraintViolation_is400() {
        assertError(handler.handle(new DataIntegrityViolationException("fk_transactions_worksheet_user")),
                400, "Invalid reference (e.g. the worksheetId does not exist)");
    }

    @Test
    void worksheetServiceUnreachable_is503() {
        assertError(handler.handle(new ResourceAccessException("Read timed out")),
                503, "The worksheet service is currently unavailable");
    }

    @Test
    void wrongContentType_is415() {
        assertError(handler.handle(new HttpMediaTypeNotSupportedException("text/xml")),
                415, "Request Content-Type is not supported");
    }

    @Test
    void wrongMethod_is405() {
        assertError(handler.handle(new HttpRequestMethodNotSupportedException("PATCH")),
                405, "HTTP method PATCH is not supported here");
    }

    @Test
    void responseStatusException_keepsItsStatusAndReason() {
        assertError(handler.handle(new ResponseStatusException(HttpStatus.CONFLICT, "already saved")), 409, "already saved");
    }

    @Test
    void responseStatusException_withoutReason_usesAGenericMessage() {
        assertError(handler.handle(new ResponseStatusException(HttpStatus.GONE)), 410, "Request failed");
    }

    @Test
    void unexpectedError_is500_andNeverLeaksTheInternalMessage() {
        ResponseEntity<ErrorResponse> response = handler.handle(new IllegalStateException("db password is hunter2"));

        assertError(response, 500, "An unexpected error occurred");
        assertThat(response.getBody().message()).doesNotContain("hunter2");
    }

}
