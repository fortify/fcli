package com.fortify.cli.ftest._common;

import java.util.concurrent.ConcurrentLinkedQueue

import org.opentest4j.TestAbortedException
import org.spockframework.runtime.extension.IAnnotationDrivenExtension
import org.spockframework.runtime.extension.IMethodInterceptor
import org.spockframework.runtime.extension.IMethodInvocation
import org.spockframework.runtime.model.FeatureInfo
import org.spockframework.runtime.model.SpecInfo

/**
 * Implements {@link KnownFlaky}: retries failing feature methods, and converts remaining failures
 * into aborted tests, which don't fail the test run and don't cause subsequent features in
 * {@code @Stepwise} specs to be skipped. Failures are recorded in {@link #FAILURES}, for
 * reporting by TestRunner.
 */
public class KnownFlakyExtension implements IAnnotationDrivenExtension<KnownFlaky> {
    public static final Queue<String> FAILURES = new ConcurrentLinkedQueue<>()

    @Override
    public void visitSpecAnnotation(KnownFlaky annotation, SpecInfo spec) {
        spec.features.each { visitFeatureAnnotation(annotation, it) }
    }

    @Override
    public void visitFeatureAnnotation(KnownFlaky annotation, FeatureInfo feature) {
        // Feature method interceptors only wrap the feature method itself, so retries don't
        // re-run setup() and cleanup()
        feature.featureMethod.addInterceptor(new KnownFlakyInterceptor(annotation))
    }

    private static class KnownFlakyInterceptor implements IMethodInterceptor {
        private final KnownFlaky annotation

        KnownFlakyInterceptor(KnownFlaky annotation) {
            this.annotation = annotation
        }

        @Override
        public void intercept(IMethodInvocation invocation) throws Throwable {
            def name = invocation.iteration?.displayName ?: invocation.feature.name
            Throwable lastFailure = null
            for (int attempt = 0; attempt <= annotation.retries(); attempt++) {
                try {
                    invocation.proceed()
                    return
                } catch (TestAbortedException e) {
                    throw e
                } catch (Throwable t) {
                    lastFailure = t
                    System.err.println("Known-flaky test ${name} failed (attempt ${attempt + 1} of ${annotation.retries() + 1}): ${t}")
                }
            }
            def msg = "Known-flaky test failed after ${annotation.retries()} retries: ${name}: ${annotation.value()}"
            FAILURES.add(msg.toString())
            throw new TestAbortedException(msg.toString(), lastFailure)
        }
    }
}
