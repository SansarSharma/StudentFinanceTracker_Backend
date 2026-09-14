package com.studentfinancetracker.systemService.Config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Caps the size of request bodies. The server limits form posts and multipart uploads on its own,
 * but not a JSON body, so without this filter an unauthenticated caller could make the application
 * buffer an arbitrarily large request. The cap is app.http.max-request-body-size (64KB by default)
 * and applies on both ports.
 *
 * Flow:
 *   1. A multipart request is accepted only on a path listed in app.http.multipart-paths
 *      (/csv/import by default). On any other path it is answered with 415 and the body is never
 *      read: Spring parses a multipart body on every path it reaches, before the controller and the
 *      login rate limits run, so without this check anyone could make the server parse and store
 *      uploads on the open /auth endpoints.
 *   2. On a listed path, a declared Content-Length above spring.servlet.multipart.max-request-size
 *      is answered with 413 before authentication. Otherwise the request passes through and the
 *      upload is limited by spring.servlet.multipart.* while it is parsed, which only happens once
 *      the security chain has let the request through.
 *   3. A Content-Length above the cap is answered with 413 immediately, and the body is never read.
 *   4. A Content-Length within the cap passes through; the server never delivers more than it
 *      declares.
 *   5. A request without Content-Length (chunked) is wrapped so that its bytes are counted while
 *      they are read. Reading past the cap fails, which the modules report as 400 'Malformed or
 *      missing request body'.
 *
 * Used by: the servlet container, for every request.
 *
 * Notes:
 *   - It runs ahead of every other filter that can read a body. Spring Boot's form-content filter
 *     runs before Spring Security and reads the whole body of any form-encoded PUT, PATCH or
 *     DELETE, on any path and before authentication, so a cap placed after the security chain would
 *     leave that read unlimited.
 *   - Trade-off: because it runs before the security chain's CORS handling, the 413 carries no CORS
 *     headers, and a cross-origin browser reports a failed request instead of showing the 413 body.
 *     No legitimate client sends a body this large. The same holds for the 415.
 *   - A multipart body is not wrapped: the server reads the parts from its own stream, so a wrapper
 *     could not count them. Its size is bounded by spring.servlet.multipart.* instead.
 *   - Upload paths are matched exactly against the raw request URI, so an encoded or otherwise
 *     unusual spelling of an upload path is refused rather than let through.
 *   - A cap of zero or less stops the application at startup, for the body cap and the multipart
 *     cap alike.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestSizeLimitFilter extends OncePerRequestFilter {

    private final long maxBytes;
    private final long maxMultipartBytes;
    private final Set<String> multipartPaths;

    public RequestSizeLimitFilter(@Value("${app.http.max-request-body-size:64KB}") DataSize maxRequestBodySize,
                                  @Value("${spring.servlet.multipart.max-request-size:10MB}") DataSize maxMultipartRequestSize,
                                  @Value("${app.http.multipart-paths:/csv/import}") Set<String> multipartPaths) {
        if (maxRequestBodySize.toBytes() <= 0) {
            throw new IllegalStateException("app.http.max-request-body-size must be greater than zero");
        }
        if (maxMultipartRequestSize.toBytes() <= 0) {
            throw new IllegalStateException("spring.servlet.multipart.max-request-size must be greater than zero");
        }
        this.maxBytes = maxRequestBodySize.toBytes();
        this.maxMultipartBytes = maxMultipartRequestSize.toBytes();
        this.multipartPaths = Set.copyOf(multipartPaths);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String contentType = request.getContentType();
        if (contentType != null && contentType.strip().toLowerCase(Locale.ROOT).startsWith("multipart/")) {
            if (!multipartPaths.contains(request.getRequestURI())) {
                writeUnsupportedMediaType(response);
                return;
            }
            if (request.getContentLengthLong() > maxMultipartBytes) {
                writePayloadTooLarge(response);
                return;
            }
            chain.doFilter(request, response);
            return;
        }

        long declared = request.getContentLengthLong();
        if (declared > maxBytes) {
            writePayloadTooLarge(response);
            return;
        }
        if (declared >= 0) {
            chain.doFilter(request, response);
            return;
        }
        chain.doFilter(new CappedRequest(request, maxBytes), response);
    }

    private void writePayloadTooLarge(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(
                "{\"status\":413,\"error\":\"Payload Too Large\",\"message\":\"The request body exceeds the maximum allowed size\"}");
    }

    private void writeUnsupportedMediaType(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(
                "{\"status\":415,\"error\":\"Unsupported Media Type\",\"message\":\"Multipart request bodies are not accepted on this path\"}");
    }

    private static final class CappedRequest extends HttpServletRequestWrapper {

        private final long maxBytes;
        private ServletInputStream stream;
        private BufferedReader reader;

        CappedRequest(HttpServletRequest request, long maxBytes) {
            super(request);
            this.maxBytes = maxBytes;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (stream == null) {
                stream = new CappedInputStream(super.getInputStream(), maxBytes);
            }
            return stream;
        }

        @Override
        public BufferedReader getReader() throws IOException {
            if (reader == null) {
                String encoding = getCharacterEncoding();
                Charset charset = encoding != null ? Charset.forName(encoding) : StandardCharsets.UTF_8;
                reader = new BufferedReader(new InputStreamReader(getInputStream(), charset));
            }
            return reader;
        }
    }

    private static final class CappedInputStream extends ServletInputStream {

        private final ServletInputStream delegate;
        private final long maxBytes;
        private long total;

        CappedInputStream(ServletInputStream delegate, long maxBytes) {
            this.delegate = delegate;
            this.maxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            int value = delegate.read();
            if (value != -1) {
                count(1);
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = delegate.read(buffer, offset, length);
            if (read > 0) {
                count(read);
            }
            return read;
        }

        private void count(int bytes) throws IOException {
            total += bytes;
            if (total > maxBytes) {
                throw new IOException("Request body exceeds the " + maxBytes + "-byte limit");
            }
        }

        @Override
        public boolean isFinished() {
            return delegate.isFinished();
        }

        @Override
        public boolean isReady() {
            return delegate.isReady();
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            delegate.setReadListener(readListener);
        }
    }

}