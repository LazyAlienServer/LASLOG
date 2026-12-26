package org.las.log.work;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.function.Function;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BinaryResponse;
import org.las.log.api.BrowserRequest;
import org.las.log.api.BrowserResponse;
import org.las.log.api.RequestIdFilter;
import org.las.log.project.ProjectMediaService.Read;
import org.las.log.project.ProjectMediaService.StoredImage;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.OpenedContentFile.ReadMode;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** One byte policy for full project images and exact owner thumbnail projections. */
final class ProjectMediaTransfers {
    @FunctionalInterface
    interface Reader {
        StoredImage current(Function<Read, StoredImage> use);
    }

    private final ContentFileStore store;

    ProjectMediaTransfers(ContentFileStore store) {
        this.store = store;
    }

    ResponseEntity<?> thumbnail(HttpServletRequest request, Reader reader) {
        return response(request, reader, ContentFileStore.Variant.THUMBNAIL, false, false, true);
    }

    ResponseEntity<?> response(
            HttpServletRequest request,
            Reader reader,
            ContentFileStore.Variant variant,
            boolean head,
            boolean attachment,
            boolean strictPreview) {
        var scope = ContentFileReadScope.current(request);
        var row =
                reader.current(
                        read -> {
                            var image = read.image();
                            if (!store.storeId().equals(image.storeId()))
                                throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
                            var lease =
                                    store.selectRead(
                                            image.imageId(),
                                            image.size(),
                                            image.sha256(),
                                            image.mediaType(),
                                            variant);
                            if (strictPreview
                                    && !(lease instanceof ContentFileStore.VariantReadLease)) {
                                try {
                                    lease.close();
                                } catch (IOException failure) {
                                    throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
                                }
                                store.queueVariants(
                                        image.imageId(),
                                        image.size(),
                                        image.sha256(),
                                        image.mediaType());
                                throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                            }
                            scope.adopt(read.principal(), lease, read.proof(), read.deadline());
                            return image;
                        });
        if (variant != null && !scope.derived()) {
            store.queueVariants(row.imageId(), row.size(), row.sha256(), row.mediaType());
            if (row.animated())
                return BrowserResponse.error(request, ApiErrorCode.ANIMATED_PREVIEW_UNAVAILABLE);
        }
        try {
            scope.preflight();
        } catch (IOException failure) {
            throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        }
        reader.current(
                read -> {
                    if (!row.equals(read.image()))
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    scope.narrow(read.deadline());
                    return read.image();
                });
        var mode = attachment ? ReadMode.ATTACHMENT : ReadMode.INLINE;
        var opened = scope.response("image." + row.mediaType().substring(6), row.mediaType(), mode);
        var headers = new HttpHeaders();
        String etag = '"' + opened.sha256() + '"';
        headers.setETag(etag);
        headers.setCacheControl("no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("X-Request-Id", RequestIdFilter.requestId(request));
        if (opened.animatedSource()) headers.set("X-Image-Animated", "true");
        headers.setContentType(MediaType.parseMediaType(opened.mediaType()));
        headers.setContentDisposition(
                ContentDisposition.builder(attachment ? "attachment" : "inline")
                        .filename(opened.name())
                        .build());
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        String ifRange = BrowserRequest.header(request, "If-Range", false);
        if (ifRange != null && !ifRange.equals(etag)) scope.suppressRange(true);
        BinaryResponse.handoff(request);
        if (head) {
            headers.setContentLength(opened.size());
            return ResponseEntity.ok().headers(headers).build();
        }
        return ResponseEntity.ok().headers(headers).body(opened.resource());
    }
}
