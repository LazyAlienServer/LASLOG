package org.las.log.api;

/** Internal nonnegative version serialized explicitly as decimal text, never a rounded JS number. */
public record ResourceVersion(long value) {

    public ResourceVersion {
        if (value < 0) {
            throw new IllegalArgumentException("Resource version must be nonnegative");
        }
    }

    public String wireValue() {
        return Long.toString(value);
    }

    public String etag() {
        return "\"v" + wireValue() + "\"";
    }

    public void requireIfMatch(String header) {
        requireRepresentation(header,etag());
    }

    public static void requireRepresentation(String header,String currentEtag) {
        if (header == null) {
            throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        }
        // Parse RFC entity-tag lists without splitting commas occurring inside a quoted opaque tag.
        if (header.trim().equals("*")) {
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
        }
        var matcher = java.util.regex.Pattern.compile("\\s*((?:W/)?\"[\\x21\\x23-\\x7E\\x80-\\xFF]*\")\\s*(,|$)")
                .matcher(header);
        int position = 0;
        boolean matches = false;
        boolean ended = false;
        while (position < header.length() && matcher.find(position) && matcher.start() == position) {
            matches |= currentEtag.equals(matcher.group(1));
            position = matcher.end();
            ended = matcher.group(2).isEmpty();
            if (ended) break;
        }
        if (!ended || position != header.length()) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
        if (!matches) throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }
}
