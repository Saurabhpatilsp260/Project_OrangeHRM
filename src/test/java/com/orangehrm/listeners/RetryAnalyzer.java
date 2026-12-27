package com.orangehrm.listeners;

import com.orangehrm.config.ConfigReader;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Configurable TestNG {@link IRetryAnalyzer} for handling transient/flaky test failures.
 * <p>
 * Controlled via {@code config.properties} or JVM system properties:
 * <ul>
 *     <li>{@code retry.enabled} (default: {@code true})</li>
 *     <li>{@code retry.max.attempts} (default: {@code 2}) — retries after the initial failure</li>
 *     <li>{@code retry.delay.ms} (default: {@code 0}) — optional pause before each retry</li>
 * </ul>
 */
public class RetryAnalyzer implements IRetryAnalyzer {

    public static final String ENABLED_KEY = "retry.enabled";
    public static final String MAX_ATTEMPTS_KEY = "retry.max.attempts";
    public static final String DELAY_MS_KEY = "retry.delay.ms";

    public static final String ATTR_RETRY_ATTEMPT = "retry.attempt";
    public static final String ATTR_MAX_RETRIES = "retry.maxRetries";

    private static final int DEFAULT_MAX_ATTEMPTS = 2;
    private static final long DEFAULT_DELAY_MS = 0L;

    private static final ConcurrentHashMap<String, Integer> CURRENT_RETRY_ATTEMPTS = new ConcurrentHashMap<>();

    /**
     * Tracks retry count for this analyzer instance (TestNG creates/caches one instance per test invocation).
     */
    private int retryCount = 0;

    @Override
    public boolean retry(ITestResult result) {
        if (result == null) {
            return false;
        }

        boolean enabled = ConfigReader.getBoolean(ENABLED_KEY, true);
        int maxRetries = Math.max(0, ConfigReader.getInt(MAX_ATTEMPTS_KEY, DEFAULT_MAX_ATTEMPTS));
        result.setAttribute(ATTR_MAX_RETRIES, maxRetries);

        if (!enabled || maxRetries == 0) {
            clearRetryState(result);
            return false;
        }

        if (retryCount < maxRetries) {
            retryCount++;
            String key = buildInvocationKey(result);
            CURRENT_RETRY_ATTEMPTS.put(key, retryCount);
            result.setAttribute(ATTR_RETRY_ATTEMPT, retryCount);

            long delayMs = readDelayMs();
            String testName = result.getMethod() != null ? result.getMethod().getMethodName() : "unknown";
            String testContext = getContextName(result);
            System.out.printf(
                    "[RetryAnalyzer] Retrying '%s' [%s] — attempt %d of %d (delay: %d ms)%n",
                    testName, testContext, retryCount, maxRetries, delayMs
            );

            if (delayMs > 0) {
                pauseBeforeRetry(delayMs);
            }
            return true;
        }

        result.setAttribute(ATTR_RETRY_ATTEMPT, retryCount);
        return false;
    }

    /**
     * Returns the current retry attempt number for the given test result:
     * {@code 0} for the initial run, {@code 1} for the first retry, {@code 2} for the second retry, etc.
     */
    public static int getRetryAttempt(ITestResult result) {
        if (result == null) {
            return 0;
        }
        Object attr = result.getAttribute(ATTR_RETRY_ATTEMPT);
        if (attr instanceof Integer attempt) {
            return attempt;
        }
        return CURRENT_RETRY_ATTEMPTS.getOrDefault(buildInvocationKey(result), 0);
    }

    /**
     * Returns the configured maximum number of retry attempts ({@code 0} when retries are disabled).
     */
    public static int getMaxRetries() {
        if (!ConfigReader.getBoolean(ENABLED_KEY, true)) {
            return 0;
        }
        return Math.max(0, ConfigReader.getInt(MAX_ATTEMPTS_KEY, DEFAULT_MAX_ATTEMPTS));
    }

    /**
     * Clears tracked retry state for a completed test invocation (called on final pass, final failure, or non-retried skip).
     */
    public static void clearRetryState(ITestResult result) {
        if (result != null) {
            CURRENT_RETRY_ATTEMPTS.remove(buildInvocationKey(result));
        }
    }

    private static long readDelayMs() {
        String raw = ConfigReader.get(DELAY_MS_KEY, String.valueOf(DEFAULT_DELAY_MS));
        try {
            return Math.max(0L, Long.parseLong(raw));
        } catch (NumberFormatException e) {
            return DEFAULT_DELAY_MS;
        }
    }

    private static void pauseBeforeRetry(long delayMs) {
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String getContextName(ITestResult result) {
        if (result.getTestContext() != null && result.getTestContext().getName() != null) {
            return result.getTestContext().getName();
        }
        return "default";
    }

    private static String buildInvocationKey(ITestResult result) {
        String contextName = getContextName(result);
        String className = result.getTestClass() != null
                ? result.getTestClass().getName()
                : (result.getInstanceName() != null ? result.getInstanceName() : "unknownClass");
        String methodName = result.getMethod() != null ? result.getMethod().getMethodName() : "unknownMethod";
        int paramHash = Arrays.deepHashCode(result.getParameters());
        return contextName + "|" + className + "#" + methodName + "|" + result.getParameterIndex() + "|" + paramHash;
    }
}
