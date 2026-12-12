package org.las.log.identity.session.sdk;

import org.las.sso.client.LasSsoClientAutoConfiguration;
import org.springframework.context.annotation.DeferredImportSelector;
import org.springframework.core.type.AnnotationMetadata;

/** Explicit public SDK import after application adapters; never a moving sibling input. */
public final class FixedSdkConfigurationImport implements DeferredImportSelector {
    @Override public String[] selectImports(AnnotationMetadata metadata) {
        return new String[]{LasSsoClientAutoConfiguration.class.getName()};
    }
}
