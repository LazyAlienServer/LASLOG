package org.las.log.storage;

import java.io.*;
import java.util.UUID;
import org.springframework.core.io.AbstractResource;

/** Not InputStreamResource: Spring may reopen this immutable object for multipart ranges. */
public final class PinnedContentFileResource extends AbstractResource {
    private final ContentFileReadScope scope;
    private final UUID id;
    private final String name;
    private final long length;

    public PinnedContentFileResource(
            ContentFileReadScope scope, UUID id, String name, long length) {
        this.scope = scope;
        this.id = id;
        this.name = name;
        this.length = length;
    }

    @Override
    public String getDescription() {
        return "work-file:" + id;
    }

    @Override
    public String getFilename() {
        return name;
    }

    @Override
    public long contentLength() {
        return length;
    }

    @Override
    public boolean exists() {
        return true;
    }

    @Override
    public boolean isReadable() {
        return true;
    }

    @Override
    public InputStream getInputStream() throws IOException {
        return scope.open();
    }
}
