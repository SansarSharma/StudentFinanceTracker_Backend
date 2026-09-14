package com.studentfinancetracker.systemService.Config;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.core.annotation.Order;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests RequestSizeLimitFilter as a plain object, without Spring, with a 1KB body cap and a 16KB
 * multipart cap.
 *
 * Flow:
 *   1. DeclaredLength: a body that declares more than the cap is answered with a JSON 413 and never
 *      reaches the rest of the chain, on every method and path; a body at or under the cap passes
 *      through untouched.
 *   2. MultipartOnTheUploadPath: on the upload path a multipart body is bounded by the multipart
 *      cap, not the body cap. Declaring more than it is a 413 before authentication; a body of
 *      unknown length passes through unwrapped, because the multipart limits bound it while it is
 *      parsed. The multipart content type is recognized in any case.
 *   3. MultipartElsewhere: a multipart body on any other path, including an unusual spelling of the
 *      upload path, another multipart subtype or a content type with leading whitespace, is
 *      answered with a JSON 415 and never read. The upload paths come from config.
 *   4. UnknownLength: a body without Content-Length is counted while it is read, and reading past
 *      the cap fails whether it is read in blocks, byte by byte or through the reader. A body that
 *      is never read is not rejected.
 *   5. Configuration: a cap of zero or less stops startup, the filter is ordered ahead of every
 *      filter that can read a body, and a larger configured cap admits a larger body.
 *
 * Notes:
 *   - jsonPostOfUnknownLength and the unknown-length upload report a Content-Length of -1, which is
 *     what a chunked request looks like to the application.
 *   - Spring parses a multipart body on every path it reaches, before the controller and the login
 *     rate limits, which is why multipart is refused outside the upload path.
 *   - Spring Boot's form-content filter (order -9900) reads the whole body of a form-encoded PUT,
 *     PATCH or DELETE on any path before authentication, and Spring Security runs at -100. The
 *     filter must run before both, or that body is read into memory without a limit.
 *   - In theCapComesFromConfig_aLargerCapAdmitsALargerBody, the body is too big for the 1KB cap but
 *     fits the 64KB one.
 */
class RequestSizeLimitFilterTest {

    private static final int CAP_BYTES = 1024;
    private static final int MULTIPART_CAP_BYTES = 16 * 1024;
    private static final String UPLOAD_PATH = "/csv/import";

    private RequestSizeLimitFilter filter;
    private MockHttpServletResponse response;
    private MockFilterChain chain;

    @BeforeEach
    void setUp() {
        filter = new RequestSizeLimitFilter(DataSize.ofKilobytes(1), DataSize.ofKilobytes(16), Set.of(UPLOAD_PATH));
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
    }

    private static byte[] bodyOf(int bytes) {
        return "x".repeat(bytes).getBytes(StandardCharsets.UTF_8);
    }

    private static MockHttpServletRequest jsonPost(int bodyBytes) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/login");
        request.setContentType("application/json");
        request.setContent(bodyOf(bodyBytes));
        return request;
    }

    private static MockHttpServletRequest jsonPostOfUnknownLength(int bodyBytes) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/login") {
            @Override
            public int getContentLength() {
                return -1;
            }

            @Override
            public long getContentLengthLong() {
                return -1L;
            }
        };
        request.setContentType("application/json");
        request.setContent(bodyOf(bodyBytes));
        return request;
    }

    private static MockHttpServletRequest multipartPost(String path, int bodyBytes) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setContentType("multipart/form-data; boundary=----sft");
        request.setContent(bodyOf(bodyBytes));
        return request;
    }

    @Nested
    class DeclaredLength {

        @Test
        void bodyLargerThanTheCap_is413_andNeverReachesTheApp() throws Exception {
            filter.doFilter(jsonPost(CAP_BYTES + 1), response, chain);

            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(chain.getRequest()).as("the rest of the chain must not run").isNull();
        }

        @Test
        void the413_isACleanJsonError() throws Exception {
            filter.doFilter(jsonPost(CAP_BYTES * 100), response, chain);

            assertThat(response.getContentType()).startsWith("application/json");
            assertThat(response.getContentAsString())
                    .contains("\"status\":413")
                    .contains("\"error\":\"Payload Too Large\"")
                    .contains("\"message\":\"The request body exceeds the maximum allowed size\"");
        }

        @Test
        void bodyOfExactlyTheCap_passesThrough_untouched() throws Exception {
            MockHttpServletRequest request = jsonPost(CAP_BYTES);

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @Test
        void anOrdinarySmallBody_passesThrough_untouched() throws Exception {
            MockHttpServletRequest request = jsonPost(64);

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
        }

        @Test
        void aFormEncodedPut_largerThanTheCap_is413_soNoEarlierFilterGetsToReadIt() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/anything");
            request.setContentType("application/x-www-form-urlencoded");
            request.setContent(bodyOf(CAP_BYTES + 1));

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(chain.getRequest()).isNull();
        }

        @Test
        void theCapAppliesToEveryMethodAndPath_notJustLogin() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/transactions/100");
            request.setContentType("application/json");
            request.setContent(bodyOf(CAP_BYTES + 1));

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(chain.getRequest()).isNull();
        }
    }

    @Nested
    class MultipartOnTheUploadPath {

        @Test
        void anUploadLargerThanTheBodyCap_passesThrough_untouched() throws Exception {
            MockHttpServletRequest request = multipartPost(UPLOAD_PATH, CAP_BYTES * 10);

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @Test
        void anUploadOfExactlyTheMultipartCap_passesThrough() throws Exception {
            MockHttpServletRequest request = multipartPost(UPLOAD_PATH, MULTIPART_CAP_BYTES);

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
        }

        @Test
        void anUploadDeclaringMoreThanTheMultipartCap_is413_beforeAuthentication() throws Exception {
            filter.doFilter(multipartPost(UPLOAD_PATH, MULTIPART_CAP_BYTES + 1), response, chain);

            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(chain.getRequest()).isNull();
            assertThat(response.getContentAsString()).contains("\"status\":413");
        }

        @Test
        void anUploadOfUnknownLength_passesThroughUnwrapped_theMultipartLimitsBoundItWhileParsing() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", UPLOAD_PATH) {
                @Override
                public int getContentLength() {
                    return -1;
                }

                @Override
                public long getContentLengthLong() {
                    return -1L;
                }
            };
            request.setContentType("multipart/form-data; boundary=----sft");
            request.setContent(bodyOf(MULTIPART_CAP_BYTES * 2));

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
        }

        @Test
        void theMultipartContentType_isRecognizedInAnyCase() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", UPLOAD_PATH);
            request.setContentType("Multipart/Form-Data; boundary=----sft");
            request.setContent(bodyOf(CAP_BYTES * 10));

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
        }
    }

    @Nested
    class MultipartElsewhere {

        @Test
        void aMultipartBodyToTheOpenLoginEndpoint_is415_andIsNeverRead() throws Exception {
            filter.doFilter(multipartPost("/auth/login", 64), response, chain);

            assertThat(response.getStatus()).isEqualTo(415);
            assertThat(chain.getRequest()).isNull();
            assertThat(response.getContentType()).startsWith("application/json");
            assertThat(response.getContentAsString())
                    .contains("\"status\":415")
                    .contains("\"error\":\"Unsupported Media Type\"")
                    .contains("\"message\":\"Multipart request bodies are not accepted on this path\"");
        }

        @ParameterizedTest
        @ValueSource(strings = {"/auth/register", "/auth/admin/login", "/transactions", "/csv/export", "/error"})
        void aMultipartBodyToAnyNonUploadPath_is415(String path) throws Exception {
            filter.doFilter(multipartPost(path, 64), response, chain);

            assertThat(response.getStatus()).isEqualTo(415);
            assertThat(chain.getRequest()).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"/csv/%69mport", "/CSV/IMPORT", "/csv/import/", "/csv/import;x=1"})
        void anUnusualSpellingOfTheUploadPath_isRefused_notLetThrough(String path) throws Exception {
            filter.doFilter(multipartPost(path, 64), response, chain);

            assertThat(response.getStatus()).isEqualTo(415);
            assertThat(chain.getRequest()).isNull();
        }

        @Test
        void anotherMultipartSubtype_isTreatedAsMultipart() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/login");
            request.setContentType("multipart/mixed; boundary=----sft");
            request.setContent(bodyOf(64));

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(415);
        }

        @Test
        void leadingWhitespaceInTheContentType_doesNotSneakPast() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/login");
            request.setContentType(" multipart/form-data; boundary=----sft");
            request.setContent(bodyOf(64));

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(415);
        }

        @Test
        void theUploadPathsComeFromConfig() throws Exception {
            RequestSizeLimitFilter custom = new RequestSizeLimitFilter(
                    DataSize.ofKilobytes(1), DataSize.ofKilobytes(16), Set.of("/files/upload"));
            MockHttpServletResponse allowedResponse = new MockHttpServletResponse();
            MockFilterChain allowedChain = new MockFilterChain();
            MockHttpServletRequest allowed = multipartPost("/files/upload", 64);

            custom.doFilter(multipartPost(UPLOAD_PATH, 64), response, chain);
            custom.doFilter(allowed, allowedResponse, allowedChain);

            assertThat(response.getStatus()).as("not listed in this config").isEqualTo(415);
            assertThat(allowedChain.getRequest()).isSameAs(allowed);
        }
    }

    @Nested
    class UnknownLength {

        @Test
        void aRequestWithNoBody_passesThrough() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/worksheets");

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isNotNull();
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @Test
        void aBodyUnderTheCap_isReadInFull() throws Exception {
            AtomicReference<byte[]> seen = new AtomicReference<>();
            FilterChain readsTheBody = (request, servletResponse) -> seen.set(request.getInputStream().readAllBytes());

            filter.doFilter(jsonPostOfUnknownLength(CAP_BYTES), response, readsTheBody);

            assertThat(seen.get()).hasSize(CAP_BYTES);
        }

        @Test
        void aBodyOverTheCap_failsWhileItIsBeingRead_insteadOfBeingBufferedWithoutLimit() {
            FilterChain readsTheBody = (request, servletResponse) -> request.getInputStream().readAllBytes();

            assertThatThrownBy(() -> filter.doFilter(jsonPostOfUnknownLength(CAP_BYTES + 1), response, readsTheBody))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("exceeds the " + CAP_BYTES + "-byte limit");
        }

        @Test
        void aBodyOverTheCap_alsoFailsWhenReadByteByByte() {
            FilterChain readsByteByByte = (request, servletResponse) -> {
                var stream = request.getInputStream();
                while (stream.read() != -1) {
                }
            };

            assertThatThrownBy(() -> filter.doFilter(jsonPostOfUnknownLength(CAP_BYTES + 1), response, readsByteByByte))
                    .isInstanceOf(IOException.class);
        }

        @Test
        void aBodyOverTheCap_alsoFailsWhenReadThroughTheReader() {
            FilterChain readsText = (request, servletResponse) -> {
                var reader = request.getReader();
                while (reader.read() != -1) {
                }
            };

            assertThatThrownBy(() -> filter.doFilter(jsonPostOfUnknownLength(CAP_BYTES * 4), response, readsText))
                    .isInstanceOf(IOException.class);
        }

        @Test
        void aBodyThatIsNeverRead_isNotRejected_nothingWasBuffered() throws Exception {
            AtomicBoolean reached = new AtomicBoolean(false);
            FilterChain ignoresTheBody = (request, servletResponse) -> reached.set(true);

            filter.doFilter(jsonPostOfUnknownLength(CAP_BYTES * 4), response, ignoresTheBody);

            assertThat(reached).isTrue();
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }

    @Nested
    class Configuration {

        @ParameterizedTest
        @ValueSource(longs = {0L, -1L})
        void aBodyCapOfZeroOrLess_refusesToStart_ratherThanBlockingEveryRequest(long bytes) {
            assertThatThrownBy(() -> new RequestSizeLimitFilter(DataSize.ofBytes(bytes), DataSize.ofKilobytes(16), Set.of(UPLOAD_PATH)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("app.http.max-request-body-size");
        }

        @ParameterizedTest
        @ValueSource(longs = {0L, -1L})
        void aMultipartCapOfZeroOrLess_refusesToStart(long bytes) {
            assertThatThrownBy(() -> new RequestSizeLimitFilter(DataSize.ofKilobytes(1), DataSize.ofBytes(bytes), Set.of(UPLOAD_PATH)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("spring.servlet.multipart.max-request-size");
        }

        @Test
        void theFilterIsOrderedAheadOfEveryFilterThatCanReadABody() {
            int order = RequestSizeLimitFilter.class.getAnnotation(Order.class).value();

            assertThat(order).isLessThan(-9900);
        }

        @Test
        void theCapComesFromConfig_aLargerCapAdmitsALargerBody() throws Exception {
            RequestSizeLimitFilter roomy = new RequestSizeLimitFilter(DataSize.ofKilobytes(64), DataSize.ofKilobytes(16), Set.of(UPLOAD_PATH));
            MockHttpServletRequest request = jsonPost(CAP_BYTES + 1);

            roomy.doFilter(request, response, chain);

            assertThat(chain.getRequest()).isSameAs(request);
        }
    }

}
