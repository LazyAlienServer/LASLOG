package org.las.log.project;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import java.util.function.Function;

/**
 * Infrastructure receives validated raster facts; project authorization and ownership stay here.
 */
public interface ProjectMediaStorage {
    record Image(
            UUID id,
            UUID store,
            long size,
            String sha256,
            String media,
            int width,
            int height,
            boolean animated) {}

    <T> T upload(
            UUID actor,
            UUID key,
            String binding,
            long size,
            InputStream input,
            Function<Image, T> commit)
            throws IOException;
}
