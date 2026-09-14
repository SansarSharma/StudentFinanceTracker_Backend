package com.studentfinancetracker.adminService.Config;

import com.studentfinancetracker.adminService.Service.AdminService;
import com.studentfinancetracker.adminService.Repository.AdminRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Creates the first administrator at startup from environment variables, so no admin credential
 * ever appears in a database migration or in the source code.
 *
 * Flow:
 *   1. If at least one admin exists, do nothing.
 *   2. Read ADMIN_BOOTSTRAP_USERNAME and ADMIN_BOOTSTRAP_PASSWORD; both must be set.
 *   3. Check the username (after trimming and lowercasing: 3 to 30 characters of a-z, 0-9 and
 *      underscore) and the password (8 to 72 characters, and at most 72 bytes, which is BCrypt's
 *      limit).
 *   4. Create the admin through AdminService, which hashes the password and writes the audit
 *      record.
 *
 * Used by: Spring Boot, once at startup (ApplicationRunner), after the database migrations have
 *          run.
 * Uses: AdminRepository, AdminService.
 *
 * Notes:
 *   - Any failed check stops the application. It never starts without an admin and never falls back
 *     to a default credential.
 *   - The bootstrap password should be changed afterwards through POST /admin/password.
 */
@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);
    private static final Pattern USERNAME_PATTERN =
            Pattern.compile("^[a-z0-9_]{3,30}$");
    private static final int MIN_PASSWORD = 8;
    private static final int MAX_PASSWORD = 72;

    private final AdminRepository adminRepository;
    private final AdminService adminService;
    private final String bootstrapUsername;
    private final String bootstrapPassword;

    public AdminBootstrapRunner(AdminRepository adminRepository,
                                AdminService adminService,
                                @Value("${ADMIN_BOOTSTRAP_USERNAME:}") String bootstrapUsername,
                                @Value("${ADMIN_BOOTSTRAP_PASSWORD:}") String bootstrapPassword) {
        this.adminRepository = adminRepository;
        this.adminService = adminService;
        this.bootstrapUsername = bootstrapUsername;
        this.bootstrapPassword = bootstrapPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (adminRepository.count() > 0) {
            return;
        }
        String username = bootstrapUsername == null ? "" : bootstrapUsername.strip().toLowerCase(Locale.ROOT);
        if (username.isBlank() || bootstrapPassword.isBlank()) {
            throw new IllegalStateException(
                    "No admins exist and ADMIN_BOOTSTRAP_USERNAME / ADMIN_BOOTSTRAP_PASSWORD are not set " +
                            "— refusing to boot adminless. Set both env vars to seed the first admin.");
        }
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw new IllegalStateException(
                    "ADMIN_BOOTSTRAP_USERNAME must be 3-30 characters of lowercase letters, digits, and underscore "
                            + "(checked after trim+lowercase).");
        }
        int len = bootstrapPassword.length();
        if (len < MIN_PASSWORD || len > MAX_PASSWORD) {
            throw new IllegalStateException(
                    "ADMIN_BOOTSTRAP_PASSWORD must be " + MIN_PASSWORD + "-" + MAX_PASSWORD + " characters.");
        }
        if (bootstrapPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD) {
            throw new IllegalStateException(
                    "ADMIN_BOOTSTRAP_PASSWORD must be at most " + MAX_PASSWORD + " bytes.");
        }
        adminService.seedBootstrapAdmin(username, bootstrapPassword);
        log.info("Bootstrapped initial admin '{}' from env (admins table was empty). Rotate it via POST /admin/password.", username);
    }

}
