package com.orangehrm.factory;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.orangehrm.config.ConfigReader;

import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe Playwright factory supporting cross-browser execution (Chromium, Firefox, WebKit)
 * with per-thread {@link Playwright} and {@link Browser} reuse and fresh per-test/class
 * {@link BrowserContext} isolation.
 */
public final class PlaywrightFactory {

    private static final ThreadLocal<Playwright> PLAYWRIGHT_TL = new ThreadLocal<>();
    private static final ThreadLocal<Browser> BROWSER_TL = new ThreadLocal<>();
    private static final ThreadLocal<String> BROWSER_NAME_TL = new ThreadLocal<>();
    private static final ThreadLocal<String> REQUESTED_BROWSER_TL = new ThreadLocal<>();
    private static final ThreadLocal<BrowserContext> CONTEXT_TL = new ThreadLocal<>();
    private static final ThreadLocal<Page> PAGE_TL = new ThreadLocal<>();

    private static final Set<Browser> ALL_BROWSERS = ConcurrentHashMap.newKeySet();
    private static final Set<Playwright> ALL_PLAYWRIGHTS = ConcurrentHashMap.newKeySet();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(PlaywrightFactory::shutdownAll, "playwright-shutdown"));
    }

    private PlaywrightFactory() {
    }

    /**
     * Sets the preferred browser for the current thread (typically from a TestNG XML parameter).
     * A JVM system property {@code -Dbrowser=...} still takes precedence when explicitly supplied.
     */
    public static void setBrowser(String xmlBrowser) {
        if (xmlBrowser == null || xmlBrowser.isBlank()) {
            REQUESTED_BROWSER_TL.remove();
        } else {
            REQUESTED_BROWSER_TL.set(xmlBrowser.trim().toLowerCase());
        }
    }

    /**
     * Resolves the browser name using precedence:
     * {@code -Dbrowser} system property -> TestNG XML parameter -> {@code config.properties} -> {@code chromium}.
     */
    public static String resolveBrowserName(String xmlBrowser) {
        String systemBrowser = System.getProperty("browser");
        if (systemBrowser != null && !systemBrowser.isBlank()) {
            return systemBrowser.trim().toLowerCase();
        }
        if (xmlBrowser != null && !xmlBrowser.isBlank()) {
            return xmlBrowser.trim().toLowerCase();
        }
        return ConfigReader.get("browser", "chromium").toLowerCase();
    }

    public static String getBrowserName() {
        String active = BROWSER_NAME_TL.get();
        if (active != null && !active.isBlank()) {
            return active;
        }
        return resolveBrowserName(REQUESTED_BROWSER_TL.get());
    }

    /**
     * Initializes a clean, unauthenticated browser context and navigates to {@code base.url}.
     * Used by authentication tests (e.g. {@code LoginTest}) that must start logged out.
     */
    public static Page initPage() {
        String browserName = resolveBrowserName(REQUESTED_BROWSER_TL.get());
        double timeoutMs = ConfigReader.getDouble("timeout.ms", 30000);
        double navTimeoutMs = ConfigReader.getDouble("navigation.timeout.ms", Math.max(timeoutMs, 120000));
        String baseUrl = ConfigReader.get("base.url");

        close();
        try {
            Browser browser = getOrLaunchBrowser(browserName);
            Page page = openContextAndPage(browser, null, timeoutMs, navTimeoutMs);
            AuthStateManager.navigateWithRetry(page, baseUrl, navTimeoutMs);
            return page;
        } catch (RuntimeException | Error e) {
            close();
            throw e;
        }
    }

    /**
     * Initializes an authenticated browser context using reusable per-browser storage state
     * (when {@code auth.state.reuse=true}) and navigates to {@code dashboard.url}.
     */
    public static Page initAuthenticatedPage() {
        String baseUrl = ConfigReader.get("base.url");
        String defaultDashboardUrl = baseUrl.replaceFirst("/auth/login/?$", "/dashboard/index");
        String dashboardUrl = ConfigReader.get("dashboard.url", defaultDashboardUrl);
        return initAuthenticatedPage(dashboardUrl);
    }

    /**
     * Initializes an authenticated browser context using reusable per-browser storage state
     * (when {@code auth.state.reuse=true}) and navigates directly to {@code targetUrl}.
     * Automatically refreshes the saved state once if the session expired or redirected to login.
     */
    public static Page initAuthenticatedPage(String targetUrl) {
        String browserName = resolveBrowserName(REQUESTED_BROWSER_TL.get());
        double timeoutMs = ConfigReader.getDouble("timeout.ms", 30000);
        double navTimeoutMs = ConfigReader.getDouble("navigation.timeout.ms", Math.max(timeoutMs, 120000));

        close();
        try {
            Browser browser = getOrLaunchBrowser(browserName);

            if (!AuthStateManager.isReuseEnabled()) {
                Page page = openContextAndPage(browser, null, timeoutMs, navTimeoutMs);
                AuthStateManager.navigateWithRetry(page, ConfigReader.get("base.url"), navTimeoutMs);
                AuthStateManager.performLoginAndWaitForDashboard(
                        page,
                        ConfigReader.get("default.username"),
                        ConfigReader.get("default.password"),
                        timeoutMs,
                        navTimeoutMs
                );
                if (!page.url().equals(targetUrl)) {
                    AuthStateManager.navigateWithRetry(page, targetUrl, navTimeoutMs);
                }
                return page;
            }

            Path statePath = AuthStateManager.ensureAuthState(browser, browserName, false);
            Page page;

            try {
                page = openContextAndPage(browser, statePath, timeoutMs, navTimeoutMs);
            } catch (PlaywrightException e) {
                close();
                System.err.println("[" + browserName + "] Failed to load saved auth state from " + statePath
                        + "; regenerating (" + e.getMessage() + ")");
                statePath = AuthStateManager.ensureAuthState(browser, browserName, true);
                page = openContextAndPage(browser, statePath, timeoutMs, navTimeoutMs);
            }

            AuthStateManager.navigateWithRetry(page, targetUrl, navTimeoutMs);

            if (isLoginPageUrl(page.url())) {
                System.err.println("[" + browserName + "] Saved auth state expired (redirected to " + page.url()
                        + "); refreshing auth state...");
                close();
                statePath = AuthStateManager.ensureAuthState(browser, browserName, true);
                page = openContextAndPage(browser, statePath, timeoutMs, navTimeoutMs);
                AuthStateManager.navigateWithRetry(page, targetUrl, navTimeoutMs);

                if (isLoginPageUrl(page.url())) {
                    throw new IllegalStateException("[" + browserName
                            + "] Authentication failed after refreshing storage state; still on " + page.url());
                }
            }
            return page;
        } catch (RuntimeException | Error e) {
            close();
            throw e;
        }
    }

    private static Browser getOrLaunchBrowser(String browserName) {
        Browser existingBrowser = BROWSER_TL.get();
        String existingName = BROWSER_NAME_TL.get();
        if (existingBrowser != null && existingBrowser.isConnected() && browserName.equals(existingName)) {
            return existingBrowser;
        }

        // If browser crashed or switched on this thread, tear down only the old browser (keep Playwright)
        closeBrowserOnThread();

        Playwright playwright = PLAYWRIGHT_TL.get();
        if (playwright == null) {
            playwright = Playwright.create();
            PLAYWRIGHT_TL.set(playwright);
            ALL_PLAYWRIGHTS.add(playwright);
        }

        BrowserType browserType = resolveBrowserType(playwright, browserName);
        boolean headless = ConfigReader.getBoolean("headless", false);
        double slowMo = ConfigReader.getDouble("slow.mo", 0);

        BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
                .setHeadless(headless)
                .setSlowMo(slowMo);

        Browser browser = browserType.launch(launchOptions);
        BROWSER_TL.set(browser);
        BROWSER_NAME_TL.set(browserName);
        ALL_BROWSERS.add(browser);
        return browser;
    }

    private static BrowserType resolveBrowserType(Playwright playwright, String browserName) {
        return switch (browserName) {
            case "chromium", "chrome" -> playwright.chromium();
            case "firefox" -> playwright.firefox();
            case "webkit", "safari" -> playwright.webkit();
            default -> throw new IllegalArgumentException(
                    "Unsupported browser '" + browserName + "'. Supported values: chromium, firefox, webkit.");
        };
    }

    private static Page openContextAndPage(
            Browser browser,
            Path storageStatePath,
            double timeoutMs,
            double navTimeoutMs
    ) {
        int width = ConfigReader.getInt("viewport.width", 1920);
        int height = ConfigReader.getInt("viewport.height", 1080);

        Browser.NewContextOptions contextOptions = new Browser.NewContextOptions()
                .setViewportSize(width, height);
        if (storageStatePath != null) {
            contextOptions.setStorageStatePath(storageStatePath);
        }

        BrowserContext context = browser.newContext(contextOptions);
        context.setDefaultTimeout(timeoutMs);
        context.setDefaultNavigationTimeout(navTimeoutMs);
        CONTEXT_TL.set(context);

        Page page = context.newPage();
        PAGE_TL.set(page);
        return page;
    }

    private static boolean isLoginPageUrl(String url) {
        return url != null && url.contains("/auth/login");
    }

    public static Page getPage() {
        return PAGE_TL.get();
    }

    public static BrowserContext getContext() {
        return CONTEXT_TL.get();
    }

    /**
     * Closes only the current thread's {@link Page} and {@link BrowserContext}, keeping
     * {@link Playwright} and {@link Browser} alive for reuse across subsequent tests on this thread.
     */
    public static void close() {
        try {
            Page page = PAGE_TL.get();
            if (page != null && !page.isClosed()) {
                page.close();
            }
            BrowserContext context = CONTEXT_TL.get();
            if (context != null) {
                context.close();
            }
        } catch (Exception ignored) {
            // Best-effort cleanup so a closed browser never masks test results.
        } finally {
            PAGE_TL.remove();
            CONTEXT_TL.remove();
        }
    }

    private static void closeBrowserOnThread() {
        close();
        Browser browser = BROWSER_TL.get();
        try {
            if (browser != null) {
                ALL_BROWSERS.remove(browser);
                browser.close();
            }
        } catch (Exception ignored) {
            // Best-effort cleanup.
        } finally {
            BROWSER_TL.remove();
            BROWSER_NAME_TL.remove();
        }
    }

    /**
     * Closes the current thread's context, browser, and Playwright instance completely.
     */
    public static void shutdownThread() {
        closeBrowserOnThread();
        Playwright playwright = PLAYWRIGHT_TL.get();
        try {
            if (playwright != null) {
                ALL_PLAYWRIGHTS.remove(playwright);
                playwright.close();
            }
        } catch (Exception ignored) {
            // Best-effort cleanup.
        } finally {
            PLAYWRIGHT_TL.remove();
            REQUESTED_BROWSER_TL.remove();
        }
    }

    /**
     * Closes all tracked {@link Browser} and {@link Playwright} instances created across all threads.
     * Safe to call multiple times (e.g., from {@code ISuiteListener.onFinish} and JVM shutdown hook).
     */
    public static synchronized void shutdownAll() {
        close();
        for (Browser browser : Set.copyOf(ALL_BROWSERS)) {
            ALL_BROWSERS.remove(browser);
            try {
                if (browser.isConnected()) {
                    browser.close();
                }
            } catch (Exception ignored) {
                // Best-effort cleanup.
            }
        }
        for (Playwright playwright : Set.copyOf(ALL_PLAYWRIGHTS)) {
            ALL_PLAYWRIGHTS.remove(playwright);
            try {
                playwright.close();
            } catch (Exception ignored) {
                // Best-effort cleanup.
            }
        }
        PAGE_TL.remove();
        CONTEXT_TL.remove();
        BROWSER_TL.remove();
        BROWSER_NAME_TL.remove();
        PLAYWRIGHT_TL.remove();
        REQUESTED_BROWSER_TL.remove();
    }
}
