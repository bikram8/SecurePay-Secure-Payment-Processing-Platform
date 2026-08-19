package com.securepay;

import org.springframework.test.context.ActiveProfilesResolver;

/**
 * Resolves which Spring profiles integration tests run under.
 *
 * A hardcoded @ActiveProfiles("test") would pin every test to H2, which would
 * make the CI "PostgreSQL" job silently run against H2 and prove nothing.
 * This reads -Dtest.profiles (or the TEST_PROFILES environment variable) and
 * falls back to "test" so the default local run is unchanged.
 *
 *   mvn verify                                    -> test (H2)
 *   mvn verify -Dtest.profiles=test,postgres      -> PostgreSQL
 */
public class TestProfileResolver implements ActiveProfilesResolver {

    @Override
    public String[] resolve(Class<?> testClass) {
        String configured = System.getProperty("test.profiles");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv("TEST_PROFILES");
        }
        if (configured == null || configured.isBlank()) {
            configured = "test";
        }
        return configured.split("\\s*,\\s*");
    }
}
