package com.studentfinancetracker.userService.Exception;

import com.studentfinancetracker.userService.Model.User;
import com.studentfinancetracker.userService.TestData;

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
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests UserExceptionHandler: each exception maps to its documented status with a clean
 * ErrorResponse body. A taken username (named in the message), an invalid username (with the rule
 * message), a reserved username (with the message and a field detail on username), a database
 * constraint violation from two registrations racing, a validation failure, a malformed body, a
 * non-numeric path id, a missing parameter and DELETED as a moderation target are 400; invalid
 * credentials are 401; an unknown user is 404, naming the id; moderating a deleted account is 409;
 * a wrong content type is 415 and a wrong method is 405; a ResponseStatusException keeps its status
 * and reason (a generic message when it has none); and anything else is a 500 that never returns
 * the internal message.
 */
class UserExceptionHandlerTest {

    private final UserExceptionHandler handler = new UserExceptionHandler();
    private TestData.Users users;

    @BeforeEach
    void setUp() {
        TestData.createUsers();
        users = TestData.getUsers();
    }

    private static void assertError(ResponseEntity<ErrorResponse> response, int status, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(status);
        assertThat(response.getBody().message()).isEqualTo(message);
    }

    @Test
    void usernameAlreadyTaken_is400_namingTheUsername() {
        User one = users.validUserOne();
        assertError(handler.handle(new UsernameAlreadyTakenException(one.getUsername())),
                400, "Username already taken: " + one.getUsername());
    }

    @Test
    void invalidUsername_is400_withTheRuleMessage() {
        assertError(handler.handle(new InvalidUsernameException("bad username")), 400, "bad username");
    }

    @Test
    void reservedUsername_is400_withAFieldDetailOnUsername() {
        ResponseEntity<ErrorResponse> response = handler.handle(new ReservedUsernameException());

        assertError(response, 400, "That username is reserved.");
        assertThat(response.getBody().details()).containsExactly("username: That username is reserved.");
    }

    @Test
    void userNotFound_is404_namingTheId() {
        User unknown = users.unknownUser();
        assertError(handler.handle(new UserNotFoundException(unknown.getId())), 404, "User not found: " + unknown.getId());
    }

    @Test
    void invalidCredentials_is401() {
        assertError(handler.handle(new InvalidCredentialsException()), 401, "Invalid username or password");
    }

    @Test
    void moderatingADeletedAccount_is409() {
        assertError(handler.handle(new AccountDeletedException()), 409, "Account is deleted");
    }

    @Test
    void settingDeletedByModeration_is400_withTheReason() {
        assertError(handler.handle(new InvalidAccountStateException("Account state DELETED is set only by account deletion")),
                400, "Account state DELETED is set only by account deletion");
    }

    @Test
    void concurrentDuplicate_dataIntegrityViolation_is400() {
        assertError(handler.handle(new DataIntegrityViolationException("uq_users_username")), 400, "Username already taken");
    }

    @Test
    void validationFailure_is400_withFieldDetails() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "userRequest");
        bindingResult.addError(new FieldError("userRequest", "username", "must not be blank"));
        MethodArgumentNotValidException exception = mock(MethodArgumentNotValidException.class);
        when(exception.getBindingResult()).thenReturn(bindingResult);

        ResponseEntity<ErrorResponse> response = handler.handle(exception);

        assertError(response, 400, "Validation failed");
        assertThat(response.getBody().details()).containsExactly("username: must not be blank");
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
    void missingParameter_is400() {
        assertError(handler.handle(new MissingServletRequestParameterException("state", "String")),
                400, "Missing required parameter: state");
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
