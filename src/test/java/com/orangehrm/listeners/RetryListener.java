package com.orangehrm.listeners;

import org.testng.IAnnotationTransformer;
import org.testng.IRetryAnalyzer;
import org.testng.annotations.ITestAnnotation;
import org.testng.internal.annotations.DisabledRetryAnalyzer;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * TestNG {@link IAnnotationTransformer} that globally attaches {@link RetryAnalyzer}
 * to every {@code @Test} method unless it explicitly specifies its own retry analyzer.
 * <p>
 * Note: TestNG only invokes {@link IAnnotationTransformer} when registered in suite XML
 * ({@code <listeners>}), not via class-level {@code @Listeners} annotations.
 */
public class RetryListener implements IAnnotationTransformer {

    @Override
    @SuppressWarnings("rawtypes")
    public void transform(
            ITestAnnotation annotation,
            Class testClass,
            Constructor testConstructor,
            Method testMethod
    ) {
        Class<? extends IRetryAnalyzer> existing = annotation.getRetryAnalyzerClass();
        if (existing == null || DisabledRetryAnalyzer.class.equals(existing)) {
            annotation.setRetryAnalyzer(RetryAnalyzer.class);
        }
    }
}
