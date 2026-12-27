package com.orangehrm.listeners;

import com.aventstack.extentreports.ExtentTest;
import com.aventstack.extentreports.MediaEntityBuilder;
import com.aventstack.extentreports.Status;
import com.microsoft.playwright.Page;
import com.orangehrm.factory.PlaywrightFactory;
import com.orangehrm.utils.ExtentReportManager;
import com.orangehrm.utils.ScreenshotUtil;
import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

/**
 * TestNG listener that integrates thread-safe ExtentReports logging, browser tagging,
 * retry/flaky-test tracking, collision-free failure screenshots, and suite-level Playwright cleanup.
 */
public class TestListener implements ITestListener, ISuiteListener {

    private static final String FLAKY_CATEGORY = "flaky";

    private String resolveBrowserForResult(ITestResult result) {
        String xmlBrowser = null;
        if (result.getTestContext() != null && result.getTestContext().getCurrentXmlTest() != null) {
            xmlBrowser = result.getTestContext().getCurrentXmlTest().getParameter("browser");
        }
        return PlaywrightFactory.resolveBrowserName(xmlBrowser);
    }

    @Override
    public void onStart(ITestContext context) {
        ExtentReportManager.getInstance();
    }

    @Override
    public void onTestStart(ITestResult result) {
        String testName = result.getMethod().getMethodName();
        String description = result.getMethod().getDescription();
        String browser = resolveBrowserForResult(result);
        String className = result.getTestClass().getRealClass().getSimpleName();
        int retryAttempt = RetryAnalyzer.getRetryAttempt(result);
        int maxRetries = RetryAnalyzer.getMaxRetries();

        String displayName = "[" + browser + "] " + testName
                + (retryAttempt > 0 ? " (Retry " + retryAttempt + "/" + maxRetries + ")" : "");

        ExtentTest test = ExtentReportManager.createTest(
                displayName,
                description == null ? "" : description
        );
        test.assignCategory(className, browser);
        test.assignDevice(browser);

        String attemptLabel = retryAttempt > 0
                ? "Retry " + retryAttempt + " of " + maxRetries
                : "Initial attempt";
        test.log(Status.INFO, "Starting test: " + testName + " | " + attemptLabel
                + " | Browser: " + browser
                + " | Thread: " + Thread.currentThread().threadId());
    }

    @Override
    public void onTestSuccess(ITestResult result) {
        ExtentTest test = ExtentReportManager.getTest();
        int retryAttempt = RetryAnalyzer.getRetryAttempt(result);
        int maxRetries = RetryAnalyzer.getMaxRetries();
        if (test != null) {
            if (retryAttempt > 0) {
                test.assignCategory(FLAKY_CATEGORY);
                test.log(Status.PASS, "FLAKY — Test passed on retry " + retryAttempt
                        + " of " + maxRetries + ": " + result.getMethod().getMethodName());
            } else {
                test.log(Status.PASS, "Test passed: " + result.getMethod().getMethodName());
            }
        }
        RetryAnalyzer.clearRetryState(result);
        ExtentReportManager.removeTest();
    }

    @Override
    public void onTestFailure(ITestResult result) {
        ExtentTest test = ExtentReportManager.getTest();
        String browser = resolveBrowserForResult(result);
        int retryAttempt = RetryAnalyzer.getRetryAttempt(result);
        int totalAttempts = retryAttempt + 1;
        if (test != null) {
            String suffix = retryAttempt > 0
                    ? " after " + totalAttempts + " attempts"
                    : "";
            test.log(Status.FAIL, "Test failed" + suffix + ": "
                    + result.getMethod().getMethodName() + " [" + browser + "]");
            if (result.getThrowable() != null) {
                test.fail(result.getThrowable());
            }

            Page page = PlaywrightFactory.getPage();
            if (page != null && !page.isClosed()) {
                try {
                    String savedPath = ScreenshotUtil.captureToFile(
                            page, result.getMethod().getMethodName() + "_" + browser);
                    String base64 = Base64.getEncoder().encodeToString(Files.readAllBytes(Path.of(savedPath)));
                    test.fail(
                            "Failure screenshot (saved at: " + savedPath + ")",
                            MediaEntityBuilder.createScreenCaptureFromBase64String(base64).build()
                    );
                } catch (Exception e) {
                    test.log(Status.WARNING, "Could not capture failure screenshot: " + e.getMessage());
                }
            }
        }
        RetryAnalyzer.clearRetryState(result);
        ExtentReportManager.removeTest();
    }

    @Override
    public void onTestSkipped(ITestResult result) {
        ExtentTest test = ExtentReportManager.getTest();
        String browser = resolveBrowserForResult(result);
        if (test == null) {
            test = ExtentReportManager.createTest(
                    "[" + browser + "] " + result.getMethod().getMethodName(),
                    result.getMethod().getDescription() == null ? "" : result.getMethod().getDescription()
            );
            test.assignCategory(result.getTestClass().getRealClass().getSimpleName(), browser);
            test.assignDevice(browser);
        }

        if (result.wasRetried()) {
            int scheduledRetry = RetryAnalyzer.getRetryAttempt(result);
            int maxRetries = RetryAnalyzer.getMaxRetries();
            test.assignCategory(FLAKY_CATEGORY);
            String retryMessage = scheduledRetry > 0
                    ? "Attempt failed — scheduling retry " + scheduledRetry + " of " + maxRetries
                    : "Attempt failed — scheduling retry";
            test.log(Status.WARNING, retryMessage + ": " + result.getMethod().getMethodName()
                    + " [" + browser + "]");
            if (result.getThrowable() != null) {
                test.warning(result.getThrowable());
            }

            Page page = PlaywrightFactory.getPage();
            if (page != null && !page.isClosed()) {
                try {
                    String savedPath = ScreenshotUtil.captureToFile(
                            page, result.getMethod().getMethodName() + "_" + browser + "_retry" + scheduledRetry);
                    String base64 = Base64.getEncoder().encodeToString(Files.readAllBytes(Path.of(savedPath)));
                    test.warning(
                            "Retry attempt screenshot (saved at: " + savedPath + ")",
                            MediaEntityBuilder.createScreenCaptureFromBase64String(base64).build()
                    );
                } catch (Exception e) {
                    test.log(Status.WARNING, "Could not capture retry screenshot: " + e.getMessage());
                }
            }
        } else {
            test.log(Status.SKIP, "Test skipped: " + result.getMethod().getMethodName());
            if (result.getThrowable() != null) {
                test.skip(result.getThrowable());
            }
            RetryAnalyzer.clearRetryState(result);
        }
        ExtentReportManager.removeTest();
    }

    @Override
    public void onFinish(ITestContext context) {
        ExtentReportManager.flush();
    }

    @Override
    public void onFinish(ISuite suite) {
        PlaywrightFactory.shutdownAll();
        ExtentReportManager.flush();
    }
}
