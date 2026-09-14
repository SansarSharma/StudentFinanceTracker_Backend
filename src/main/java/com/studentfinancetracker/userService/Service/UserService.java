package com.studentfinancetracker.userService.Service;

import com.studentfinancetracker.userService.Enums.AccountState;
import com.studentfinancetracker.userService.Exception.AccountDeletedException;
import com.studentfinancetracker.userService.Exception.InvalidAccountStateException;
import com.studentfinancetracker.userService.Exception.InvalidCredentialsException;
import com.studentfinancetracker.userService.Exception.InvalidUsernameException;
import com.studentfinancetracker.userService.Exception.ReservedUsernameException;
import com.studentfinancetracker.userService.Exception.UserNotFoundException;
import com.studentfinancetracker.userService.Exception.UsernameAlreadyTakenException;
import com.studentfinancetracker.userService.Model.User;
import com.studentfinancetracker.userService.Repository.UserRepository;
import com.studentfinancetracker.userService.Utility.ReservedUsernames;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Owns user accounts and their credentials. Passwords are hashed here on registration and checked
 * here on login, so a password hash never leaves this module.
 *
 * Flow:
 *   1. register: trim and lowercase the username, require 3 to 30 characters of a-z, 0-9 and
 *      underscore, refuse a reserved name (see ReservedUsernames), reject a name that is already
 *      taken, then store the user with a BCrypt hash. The unique index on username is the final
 *      guard against two registrations racing each other.
 *   2. verifyCredentials: look the user up by normalized username and compare the password. An
 *      unknown username and a wrong password produce the same error, and the unknown-username path
 *      still performs one hash comparison so the two cannot be told apart by response time. The
 *      user is returned with its account state; deciding what a suspended or banned state means for
 *      login is left to authenticationService. It runs without a transaction: one read by username,
 *      then the password comparison in memory, so no database connection is held while BCrypt
 *      works.
 *   3. getById, listAll: plain reads for the profile endpoint and the admin views. listAll returns
 *      the users in creation order (by id).
 *   4. setAccountState: suspend, ban or restore an account. The account's data is never deleted.
 *      DELETED cannot be set here (400), and a deleted account's state can never change (409).
 *   5. checkPassword: the first step of an account deletion. Read the user by id and compare the
 *      password; a mismatch is a 401. Like verifyCredentials it runs without a transaction.
 *   6. markDeleted: the last step of an account deletion, after authenticationService has purged
 *      the user's data. The account becomes a tombstone: state DELETED, username 'deleted-<id>' and
 *      the hash of 32 random bytes in place of the password hash. The replacement hash is computed
 *      before anything is written, then a single save writes the three fields in one short
 *      transaction. Calling it for an account that is already deleted changes nothing.
 *
 * Used by: UserDataToObject, on behalf of UserController and InternalUserController.
 * Uses: UserRepository, PasswordEncoder (PasswordConfig), ReservedUsernames.
 *
 * Notes:
 *   - The tombstone name contains a hyphen, which the registration rule never accepts, so nobody
 *     can register it before or after the deletion. The original username is freed and can be
 *     registered again.
 *   - The random bytes are never stored or returned, so no one knows a password that matches the
 *     replacement hash.
 *   - The unknown-username comparison runs against dummyHash, a real BCrypt hash encoded once in the
 *     constructor, and its result is ignored on purpose. Removing that call, or replacing the hash
 *     with a literal, would let response time reveal which usernames exist.
 */
@Service
public class UserService {

    private static final String TOMBSTONE_PREFIX = "deleted-";
    private static final int TOMBSTONE_SECRET_BYTES = 32;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-z0-9_]{3,30}$");
    private final String dummyHash;
    private final SecureRandom random = new SecureRandom();

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.dummyHash = passwordEncoder.encode("sft-dummy-user");
    }

    @Transactional
    public User register(String username, String rawPassword) {
        String normalized = normalize(username);
        requireValidUsername(normalized);
        requireNotReserved(normalized);
        if (userRepository.existsByUsername(normalized)) {
            throw new UsernameAlreadyTakenException(normalized);
        }
        return userRepository.save(new User(normalized, passwordEncoder.encode(rawPassword)));
    }

    public User verifyCredentials(String username, String rawPassword) {
        User user = userRepository.findByUsername(normalize(username)).orElse(null);
        if (user == null) {
            passwordEncoder.matches(rawPassword, dummyHash);
            throw new InvalidCredentialsException();
        }
        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }
        return user;
    }

    public User checkPassword(Long id, String rawPassword) {
        User user = getById(id);
        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }
        return user;
    }

    public User markDeleted(Long id) {
        User user = getById(id);
        if (user.getAccountState() == AccountState.DELETED) {
            return user;
        }
        String replacementHash = passwordEncoder.encode(randomSecret());
        user.markDeleted(TOMBSTONE_PREFIX + user.getId(), replacementHash);
        return userRepository.save(user);
    }

    private void requireValidUsername(String normalized) {
        if (normalized == null || !USERNAME_PATTERN.matcher(normalized).matches()) {
            throw new InvalidUsernameException(
                    "Username must be 3-30 characters using only lowercase letters, digits, and underscore.");
        }
    }

    private void requireNotReserved(String normalized) {
        if (ReservedUsernames.isReserved(normalized)) {
            throw new ReservedUsernameException();
        }
    }

    private String normalize(String username) {
        return username == null ? null : username.strip().toLowerCase(Locale.ROOT);
    }

    private String randomSecret() {
        byte[] bytes = new byte[TOMBSTONE_SECRET_BYTES];
        random.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    @Transactional(readOnly = true)
    public User getById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<User> listAll() {
        return userRepository.findAllByOrderByIdAsc();
    }

    @Transactional
    public User setAccountState(Long id, AccountState state) {
        if (state == AccountState.DELETED) {
            throw new InvalidAccountStateException("Account state DELETED is set only by account deletion");
        }
        User user = getById(id);
        if (user.getAccountState() == AccountState.DELETED) {
            throw new AccountDeletedException();
        }
        user.setAccountState(state);
        return userRepository.save(user);
    }

}
