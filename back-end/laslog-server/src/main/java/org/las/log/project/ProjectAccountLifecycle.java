package org.las.log.project;

import java.util.Optional;
import java.util.UUID;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Project-only replay. Ordering-only SSO deletion watermarks are deliberately not consulted. */
public final class ProjectAccountLifecycle {
    private final ProjectAccountLifecycleMapper mapper;
    private final TransactionTemplate transaction;
    public ProjectAccountLifecycle(ProjectAccountLifecycleMapper mapper,PlatformTransactionManager transactions){
        this.mapper=mapper;this.transaction=new TransactionTemplate(transactions);
    }
    /** Must finish before protected project traffic is exposed; failure aborts startup. */
    public void start(){transaction.executeWithoutResult(status->mapper.replayTrustedDeletions());}
    /** Minimal historical attribution; no profile labels or SSO subject are returned to consumers. */
    public Optional<ProjectAccountLifecycleMapper.DeletedUser> attribution(UUID principal){return Optional.ofNullable(mapper.deletedUser(principal));}
}
