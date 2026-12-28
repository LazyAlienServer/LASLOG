package org.las.log.platform.profile;

import java.io.*;
import java.util.UUID;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.profile.infrastructure.ProfileMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Exercise the same image normalization and cutover as the runtime, independent of scheduler
 * timing.
 */
public final class ScopedAvatarFixture {
    private ScopedAvatarFixture() {}

    public static byte[] prepare(
            AvatarBudget budget,
            ProfileMapper profiles,
            EntryMapper entry,
            JdbcClient jdbc,
            PlatformTransactionManager tx,
            UUID owner,
            UUID viewer)
            throws IOException {
        var image =
                new java.awt.image.BufferedImage(
                        256, 256, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var encoded = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", encoded);
        var pair =
                ProfileAvatar.receive(
                        new ByteArrayInputStream(encoded.toByteArray()), encoded.size());
        profiles.putAvatarPair(owner, pair.png(), pair.thumb());
        profiles.putAvatarPair(viewer, pair.png(), pair.thumb());
        var cutover = new AvatarBackfill(budget, profiles, entry, jdbc, tx, true);
        // Empty backfill scan, verification, check constraint, validation and NOT NULL.
        for (int pass = 0; pass < 5 && !budget.isOpen(); pass++) cutover.runBatch();
        budget.requireOpen();
        return pair.thumb();
    }
}
