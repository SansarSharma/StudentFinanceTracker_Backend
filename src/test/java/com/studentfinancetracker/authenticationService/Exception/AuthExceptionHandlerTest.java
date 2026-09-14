package com.studentfinancetracker.authenticationService.Exception;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests AuthExceptionHandler: every exception maps to its documented status and message, a 429
 * carries Retry-After in the header and the body, and an unexpected error answers 500 without
 * exposing its internal message.
 *
 * Notes:
 *   - A wrong password on account deletion is a 400, not a 401: the frontend treats a 401 as a dead
 *     token and signs the user out.
 */
class AuthExceptionHandlerTest {

    private final AuthExceptionHandler handler = new AuthExceptionHandler();

    private static void assertError(ResponseEntity<ErrorResponse> response, int status, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(status);
        assertThat(response.getBody().message()).isEqualTo(message);
    }

    @Test
    void rateLimited_is429_withRetryAfterInTheHeaderAndTheBody() {
        ResponseEntity<ErrorResponse> response = handler.handle(new RateLimitExceededException(7));

        assertError(response, 429, "Too many requests. Try again in 7 second(s).");
        assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("7");
        assertThat(response.getBody().retryAfterSeconds()).isEqualTo(7L);
    }

    @Test
    void nonRateLimitErrors_leaveRetryAfterEmpty() {
        assertThat(handler.handle(new InvalidCredentialsException()).getBody().retryAfterSeconds()).isNull();
    }

    @Test
    void badCredentials_is401() {
        assertError(handler.handle(new InvalidCredentialsException()), 401, "Invalid username or password");
    }

    @Test
    void blockedAccount_is403_withTheReason() {
        assertError(handler.handle(new AccountNotActiveException("BANNED")), 403, "Your account has been banned.");
    }

    @Test
    void failedRegistration_is400_withTheReason() {
        assertError(handler.handle(new RegistrationFailedException("Username already taken: sansarone")),
                400, "Username already taken: sansarone");
    }

    @Test
    void incorrectPasswordOnAccountDeletion_is400_not401_soTheFrontendKeepsTheSession() {
        ResponseEntity<ErrorResponse> response = handler.handle(new IncorrectPasswordException());

        assertError(response, 400, "Password is incorrect");
        assertThat(response.getBody().retryAfterSeconds()).isNull();
    }

    @Test
    void validationFailure_is400_withFieldDetails() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "registerRequest");
        bindingResult.addError(new FieldError("registerRequest", "password", "size must be between 8 and 72"));
        MethodArgumentNotValidException exception = mock(MethodArgumentNotValidException.class);
        when(exception.getBindingResult()).thenReturn(bindingResult);

        ResponseEntity<ErrorResponse> response = handler.handle(exception);

        assertError(response, 400, "Validation failed");
        assertThat(response.getBody().details()).containsExactly("password: size must be between 8 and 72");
    }

    @Test
    void malformedBody_is400() {
        assertError(handler.handle(mock(HttpMessageNotReadableException.class)), 400, "Malformed or missing request body");
    }

    @Test
    void credentialServiceDown_is503() {
        assertError(handler.handle(new ResourceAccessException("Read timed out")),
                503, "A credential service is currently unavailable");
    }

    @Test
    void aPurgeServiceAnswering500_isAlso503() {
        assertError(handler.handle(HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Internal Server Error", HttpHeaders.EMPTY, new byte[0], null)),
                503, "A credential service is currently unavailable");
    }

    @Test
    void wrongContentType_is415() {
        assertError(handler.handle(new HttpMediaTypeNotSupportedException("text/xml")),
                415, "Request Content-Type is not supported");
    }

    @Test
    void wrongMethod_is405() {
        assertError(handler.handle(new HttpRequestMethodNotSupportedException("GET")),
                405, "HTTP method GET is not supported here");
    }

    @Test
    void responseStatusException_keepsItsStatusAndReason() {
        assertError(handler.handle(new ResponseStatusException(HttpStatus.CONFLICT, "nope")), 409, "nope");
    }

    @Test
    void unexpectedError_is500_andNeverLeaksTheInternalMessage() {
        ResponseEntity<ErrorResponse> response = handler.handle(new IllegalStateException("jwt secret is hunter2"));

        assertError(response, 500, "An unexpected error occurred");
        assertThat(response.getBody().message()).doesNotContain("hunter2");
    }

}
