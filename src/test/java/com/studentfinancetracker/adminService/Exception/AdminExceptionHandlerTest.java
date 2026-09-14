package com.studentfinancetracker.adminService.Exception;

import com.studentfinancetracker.testSupportService.Fixtures;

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
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import static com.studentfinancetracker.adminService.TestData.MISSING_ADMIN_ID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests AdminExceptionHandler: every exception maps to its documented status and message, and an
 * unexpected error answers 500 without exposing its internal message.
 *
 * Uses: TestData, Fixtures.
 */
class AdminExceptionHandlerTest {

    private final AdminExceptionHandler handler = new AdminExceptionHandler();

    private static void assertError(ResponseEntity<ErrorResponse> response, int status, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(status);
        assertThat(response.getBody().message()).isEqualTo(message);
    }

    @Test
    void invalidCredentials_is401() {
        assertError(handler.handle(new InvalidCredentialsException()), 401, "Invalid username or password");
    }

    @Test
    void tokenOfADeletedAdmin_is401_soTheDeadSessionIsLoggedOut() {
        assertError(handler.handle(new ActingAdminNotFoundException()), 401, "Your admin account no longer exists");
    }

    @Test
    void wrongCurrentPassword_is400_notA401_soTheAdminIsNotLoggedOut() {
        assertError(handler.handle(new IncorrectCurrentPasswordException()), 400, "Current password is incorrect");
    }

    @Test
    void selfDeletion_is400() {
        assertError(handler.handle(new SelfDeletionNotAllowedException()), 400, "An admin cannot delete their own account");
    }

    @Test
    void lastAdmin_is409() {
        assertError(handler.handle(new LastAdminException()), 409, "Cannot delete the last remaining admin");
    }

    @Test
    void moderatingADeletedUser_is409_namingTheId() {
        assertError(handler.handle(new UserAccountDeletedException(Fixtures.OWNER_USER_ID)),
                409, "Account is deleted: " + Fixtures.OWNER_USER_ID);
    }

    @Test
    void adminNotFound_is404() {
        assertError(handler.handle(new AdminNotFoundException(MISSING_ADMIN_ID)), 404, "Admin not found: " + MISSING_ADMIN_ID);
    }

    @Test
    void userNotFound_is404() {
        assertError(handler.handle(new UserNotFoundException(404L)), 404, "User not found: 404");
    }

    @Test
    void takenAdminUsername_is400() {
        assertError(handler.handle(new AdminUsernameAlreadyTakenException("admin_two")), 400, "Admin username already taken: admin_two");
    }

    @Test
    void concurrentDuplicate_dataIntegrityViolation_is400() {
        assertError(handler.handle(new DataIntegrityViolationException("uq_admins_username")), 400, "Admin username already taken");
    }

    @Test
    void invalidUsername_is400() {
        assertError(handler.handle(new InvalidUsernameException("bad username")), 400, "bad username");
    }

    @Test
    void passwordTooLong_is400() {
        assertError(handler.handle(new PasswordTooLongException("Password exceeds the 72-byte limit.")),
                400, "Password exceeds the 72-byte limit.");
    }

    @Test
    void validationFailure_is400_withFieldDetails() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "changePasswordRequest");
        bindingResult.addError(new FieldError("changePasswordRequest", "newPassword", "size must be between 8 and 72"));
        MethodArgumentNotValidException exception = mock(MethodArgumentNotValidException.class);
        when(exception.getBindingResult()).thenReturn(bindingResult);

        ResponseEntity<ErrorResponse> response = handler.handle(exception);

        assertError(response, 400, "Validation failed");
        assertThat(response.getBody().details()).containsExactly("newPassword: size must be between 8 and 72");
    }

    @Test
    void malformedBody_is400() {
        assertError(handler.handle(mock(HttpMessageNotReadableException.class)), 400, "Malformed or missing request body");
    }

    @Test
    void nonNumericId_is400() {
        MethodArgumentTypeMismatchException exception = mock(MethodArgumentTypeMismatchException.class);
        when(exception.getName()).thenReturn("id");

        assertError(handler.handle(exception), 400, "Invalid parameter: id");
    }

    @Test
    void upstreamUnreachable_is503() {
        assertError(handler.handle(new ResourceAccessException("Read timed out")),
                503, "An upstream service is currently unavailable");
    }

    @Test
    void wrongContentType_is415() {
        assertError(handler.handle(new HttpMediaTypeNotSupportedException("text/xml")),
                415, "Request Content-Type is not supported");
    }

    @Test
    void wrongMethod_is405() {
        assertError(handler.handle(new HttpRequestMethodNotSupportedException("PUT")),
                405, "HTTP method PUT is not supported here");
    }

    @Test
    void responseStatusException_keepsItsStatusAndReason() {
        assertError(handler.handle(new ResponseStatusException(HttpStatus.GONE, "gone")), 410, "gone");
    }

    @Test
    void unexpectedError_is500_andNeverLeaksTheInternalMessage() {
        ResponseEntity<ErrorResponse> response = handler.handle(new IllegalStateException("db password is hunter2"));

        assertError(response, 500, "An unexpected error occurred");
        assertThat(response.getBody().message()).doesNotContain("hunter2");
    }

}
