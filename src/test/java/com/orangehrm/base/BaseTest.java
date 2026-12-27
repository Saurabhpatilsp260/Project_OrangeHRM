package com.orangehrm.base;

import com.microsoft.playwright.Page;
import com.orangehrm.factory.PlaywrightFactory;
import com.orangehrm.listeners.TestListener;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Listeners;
import org.testng.annotations.Optional;
import org.testng.annotations.Parameters;

/**
 * Base class for all TestNG tests.
 * Manages per-test Playwright browser context lifecycle (reusing Playwright &amp; Browser per thread)
 * and attaches {@link TestListener} for ExtentReports and suite-level cleanup.
 */
@Listeners(TestListener.class)
public abstract class BaseTest {

    @BeforeMethod(alwaysRun = true)
    @Parameters("browser")
    public void setUp(@Optional String browser) {
        PlaywrightFactory.setBrowser(browser);
        PlaywrightFactory.initPage();
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() {
        PlaywrightFactory.close();
    }

    protected Page getPage() {
        return PlaywrightFactory.getPage();
    }
}
