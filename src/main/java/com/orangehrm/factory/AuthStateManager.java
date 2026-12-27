package com.orangehrm.factory;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.WaitUntilState;
import com.orangehrm.config.ConfigReader;
import com.orangehrm.pages.DashboardPage;
import com.orangehrm.pages.LoginPage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Manages reusable, per-browser Playwright authentication storage state
 * ({@code storageState-<browser>.json}) so authenticated tests can skip repeating the UI login flow
 * safely during parallel cross-browser execution.
 */
public final class AuthStateManager {

    private static final int MAX_NAV_ATTEMPTS = 2;
    private static final long REFRESH_COOLDOWN_MS = 10_000L;
    private static final Pattern DASHBOARD_URL_PATTERN = Pattern.compile(".*/dashboard/index");
    private static final ConcurrentHashMap<String, Object> BROWSER_LOCKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> LAST_REFRESH_MILLIS = new ConcurrentHashMap<>();

    private AuthStateManager() {
    }

    public static boolean isReuseEnabled() {
        return ConfigReader.getBoolean("auth.state.reuse", true);
    }

    /**
     * Resolves a browser-scoped storage state path from {@code auth.state.path}
     * (e.g. {@code storageState.json} -> {@code storageState-firefox.json}).
     */
    public static Path getAuthStatePath(String browserName) {
        String configured = ConfigReader.get("auth.state.path", "storageState.json");
        String normalizedBrowser = (browserName == null || browserName.isBlank())
                ? "chromium"
                : browserName.trim().toLowerCase();

        Path basePath = Path.of(configured);
        String fileName = basePath.getFileName().toString();
        int dotIndex = fileName.lastIndexOf('.');
        String browserFileName = (dotIndex > 0)
                ? fileName.substring(0, dotIndex) + "-" + normalizedBrowser + fileName.substring(dotIndex)
                : fileName + "-" + normalizedBrowser + ".json";

        return basePath.getParent() != null
                ? basePath.getParent().resolve(browserFileName)
                : Path.of(browserFileName);
    }

    /**
     * Ensures a non-empty auth state file exists for {@code browserName}, creating or refreshing it
     * via UI login if missing, empty, or when {@code forceRefresh} is {@code true}.
     */
    public static Path ensureAuthState(Browser browser, String browserName, boolean forceRefresh) {
        String key = browserName == null ? "chromium" : browserName.trim().toLowerCase();
        Object lock = BROWSER_LOCKS.computeIfAbsent(key, ignored -> new Object());
        synchronized (lock) {
            Path statePath = getAuthStatePath(key);
            long now = System.currentTimeMillis();
            Long lastRefresh = LAST_REFRESH_MILLIS.get(key);
            if (!forceRefresh && hasUsableStateFile(statePath)) {
                return statePath;
            }
            if (forceRefresh // <-- ADDED
                    && lastRefresh != null // <-- ADDED
                    && (now - lastRefresh) < REFRESH_COOLDOWN_MS // <-- ADDED
                    && hasUsableStateFile(statePath)) { // <-- ADDED
                return statePath; // <-- ADDED
            }
            captureAuthState(browser, statePath);
            LAST_REFRESH_MILLIS.put(key, System.currentTimeMillis());
            return statePath;
        }
    }

    /**
     * Performs a fresh UI login inside a dedicated context and atomically saves cookies and
     * localStorage to {@code statePath}.
     */
    private static void captureAuthState(Browser browser, Path statePath) {
        double timeoutMs = ConfigReader.getDouble("timeout.ms", 30000);
        double navTimeoutMs = ConfigReader.getDouble("navigation.timeout.ms", Math.max(timeoutMs, 120000));
        int width = ConfigReader.getInt("viewport.width", 1920);
        int height = ConfigReader.getInt("viewport.height", 1080);
        String baseUrl = ConfigReader.get("base.url");
        String username = ConfigReader.get("default.username");
        String password = ConfigReader.get("default.password");

        Browser.NewContextOptions contextOptions = new Browser.NewContextOptions()
                .setViewportSize(width, height);

        BrowserContext authContext = browser.newContext(contextOptions);
        try {
            authContext.setDefaultTimeout(timeoutMs);
            authContext.setDefaultNavigationTimeout(navTimeoutMs);
            Page authPage = authContext.newPage();

            navigateWithRetry(authPage, baseUrl, navTimeoutMs);
            performLoginAndWaitForDashboard(authPage, username, password, timeoutMs, navTimeoutMs);

            Path parent = statePath.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tempPath = statePath.resolveSibling(statePath.getFileName().toString() + ".tmp");
            authContext.storageState(new BrowserContext.StorageStateOptions().setPath(tempPath));
            Files.move(tempPath, statePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try {
                Path tempPath = statePath.resolveSibling(statePath.getFileName().toString() + ".tmp");
                if (Files.exists(tempPath)) {
                    Files.move(tempPath, statePath, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    throw new IllegalStateException("Failed to persist auth state to " + statePath, e);
                }
            } catch (IOException fallbackError) {
                throw new IllegalStateException("Failed to persist auth state to " + statePath, fallbackError);
            }
        } finally {
            authContext.close();
        }
    }

    static void performLoginAndWaitForDashboard(
            Page page,
            String username,
            String password,
            double timeoutMs,
            double navTimeoutMs
    ) {
        page.getByPlaceholder("Username").waitFor(new Locator.WaitForOptions().setTimeout(navTimeoutMs));
        DashboardPage dashboardPage = new LoginPage(page).login(username, password);
        page.waitForURL(DASHBOARD_URL_PATTERN, new Page.WaitForURLOptions().setTimeout(navTimeoutMs));
        dashboardPage.heading().waitFor(new Locator.WaitForOptions().setTimeout(timeoutMs));
    }

    static void navigateWithRetry(Page page, String url, double navTimeoutMs) {
        Page.NavigateOptions navOptions = new Page.NavigateOptions()
                .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                .setTimeout(navTimeoutMs);
        for (int attempt = 1; attempt <= MAX_NAV_ATTEMPTS; attempt++) {
            try {
                page.navigate(url, navOptions);
                return;
            } catch (TimeoutError e) {
                if (attempt == MAX_NAV_ATTEMPTS) {
                    throw e;
                }
                System.err.println("Navigation to " + url
                        + " timed out (attempt " + attempt + "/" + MAX_NAV_ATTEMPTS
                        + "); retrying...");
            }
        }
    }

    private static boolean hasUsableStateFile(Path statePath) {
        try {
            return Files.exists(statePath) && Files.size(statePath) > 0;
        } catch (IOException e) {
            return false;
        }
    }
}
