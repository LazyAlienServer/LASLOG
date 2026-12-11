package org.las.log.platform.profile;

import java.util.UUID;
import org.las.log.platform.entry.EntryActor;

/** Wake signal only; consumers must revalidate the real caller and pending attachment. */
public record ProfileInitializationCommittedEvent(EntryActor actor, UUID principalId, boolean ready) { }
