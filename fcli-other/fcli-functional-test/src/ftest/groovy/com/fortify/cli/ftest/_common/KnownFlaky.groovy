package com.fortify.cli.ftest._common;

import java.lang.annotation.ElementType
import java.lang.annotation.Retention
import java.lang.annotation.RetentionPolicy
import java.lang.annotation.Target

import org.spockframework.runtime.extension.ExtensionAnnotation

/**
 * Marks a feature (or all features of a spec) as known to be flaky. Failing features are retried
 * up to {@link #retries()} times; if the feature still fails, it's reported as aborted with a
 * warning instead of failing the test run (see {@link KnownFlakyExtension}). Only use this for
 * tests that fail intermittently for reasons outside the code under test, like unreliable test
 * servers or external sites, and remove the annotation once the root cause has been fixed.
 */
@Target([ElementType.TYPE, ElementType.METHOD])
@Retention(RetentionPolicy.RUNTIME)
@ExtensionAnnotation(KnownFlakyExtension.class)
public @interface KnownFlaky {
    /** Why this test is known to be flaky, preferably with a link to a GitHub issue */
    String value()
    /** Number of retries before reporting the feature as a known-flaky failure */
    int retries() default 1
}
