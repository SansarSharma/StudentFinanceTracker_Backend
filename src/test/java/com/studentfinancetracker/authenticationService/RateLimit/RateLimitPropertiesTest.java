package com.studentfinancetracker.authenticationService.RateLimit;

import com.studentfinancetracker.testSupportService.MutableClock;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the startup validation of RateLimitProperties through the real Bean Validation engine, the
 * same check Spring Boot applies when it binds security.rate-limit.*; a failure there stops the
 * application.
 *
 * Uses: MutableClock.
 *
 * Notes:
 *   - rejected returns the property paths the validator refuses; an empty set means the settings
 *     are valid.
 *   - The last test shows why it matters: a bucket with a zero refill period refuses every request,
 *     forever.
 */
class RateLimitPropertiesTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void startValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void stopValidator() {
        factory.close();
    }

    private static Set<String> rejected(RateLimitProperties props) {
        return validator.validate(props).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @Test
    void theDefaults_areValid() {
        assertThat(rejected(new RateLimitProperties())).isEmpty();
    }

    @Test
    void aZeroRefillPeriod_isRejected() {
        RateLimitProperties props = new RateLimitProperties();
        props.setGlobal(new RateLimitProperties.Bucket(20, 1, Duration.ZERO));

        assertThat(rejected(props)).containsExactly("global.refillPeriod");
    }

    @Test
    void aSubMillisecondRefillPeriod_isRejected_becauseTheRateIsComputedInWholeMilliseconds() {
        RateLimitProperties props = new RateLimitProperties();
        props.setGlobal(new RateLimitProperties.Bucket(20, 1, Duration.ofNanos(500_000)));

        assertThat(rejected(props)).containsExactly("global.refillPeriod");
    }

    @Test
    void aMissingRefillPeriod_isRejected() {
        RateLimitProperties props = new RateLimitProperties();
        props.getAdminLogin().setRefillPeriod(null);

        assertThat(rejected(props)).containsExactly("adminLogin.refillPeriod");
    }

    @Test
    void zeroRefillTokens_isRejected() {
        RateLimitProperties props = new RateLimitProperties();
        props.getUserLogin().setRefillTokens(0);

        assertThat(rejected(props)).containsExactly("userLogin.refillTokens");
    }

    @Test
    void aZeroCapacity_isRejected() {
        RateLimitProperties props = new RateLimitProperties();
        props.getRegister().setCapacity(0);

        assertThat(rejected(props)).containsExactly("register.capacity");
    }

    @Test
    void theAccountDeleteBucket_isValidatedLikeTheOthers() {
        RateLimitProperties props = new RateLimitProperties();
        props.getAccountDelete().setCapacity(0);

        assertThat(rejected(props)).containsExactly("accountDelete.capacity");
    }

    @Test
    void aPerSourceCapEqualToTheThreshold_isRejected_soOneSourceCannotStartACooldownAlone() {
        RateLimitProperties props = new RateLimitProperties();
        props.getUserLoginLockout().setPerSourceCap(50);

        assertThat(rejected(props)).containsExactly("userLoginLockout.perSourceCapBelowThreshold");
    }

    @Test
    void aThresholdOfOne_isRejected() {
        RateLimitProperties props = new RateLimitProperties();
        props.getAdminLoginLockout().setFailureThreshold(1);

        assertThat(rejected(props)).contains("adminLoginLockout.failureThreshold");
    }

    @Test
    void aZeroCooldownOrWindow_isRejected() {
        RateLimitProperties props = new RateLimitProperties();
        props.getAdminLoginLockout().setCooldown(Duration.ZERO);
        props.getUserLoginLockout().setWindow(Duration.ZERO);

        assertThat(rejected(props)).containsExactlyInAnyOrder("adminLoginLockout.cooldown", "userLoginLockout.window");
    }

    @Test
    void whyItMatters_aZeroPeriodBucketWouldRefuseEveryRequestForever() {
        double rate = new RateLimitProperties.Bucket(20, 1, Duration.ZERO).refillPerSecond();
        MutableClock clock = new MutableClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(clock);

        assertThat(rate).isInfinite();
        assertThat(limiter.tryConsume("global:x", 20, rate).allowed()).as("0 x infinity = NaN tokens").isFalse();
        clock.advance(Duration.ofHours(1));
        assertThat(limiter.tryConsume("global:x", 20, rate).allowed()).as("and it never recovers").isFalse();
    }

}
