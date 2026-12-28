package org.las.log.server;

import java.net.URI;
import java.util.*;
import java.util.regex.Pattern;
import org.las.log.api.*;
import org.las.log.api.text.InputText;
import org.las.log.server.infrastructure.ServerMapper;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public record ServerPresentation(String connectionAddressOverride, List<Field> displayFields) {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<List<Field>> FIELDS = new TypeReference<>() {};
    private static final Pattern DNS_LABEL =
            Pattern.compile("[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?");
    private static final Pattern DECIMAL_IPV4 =
            Pattern.compile("(?:0|[1-9][0-9]{0,2})(?:\\.(?:0|[1-9][0-9]{0,2})){3}");

    public record Field(String label, String value) {}

    public static String address(String value) {
        if (value == null) return null;
        String normalized = InputText.text(value, 261, true, false);
        if (!normalized.matches("[a-zA-Z0-9.\\-:\\[\\]]+")) throw invalid();
        try {
            var uri = URI.create("minecraft://" + normalized);
            String host = uri.getHost();
            if (host == null || !validHost(host)) throw invalid();
            if (normalized.length() > host.length()) {
                String port = normalized.substring(host.length() + 1);
                if (!port.matches("[0-9]{1,5}") || uri.getPort() < 1 || uri.getPort() > 65535)
                    throw invalid();
            }
            return normalized;
        } catch (IllegalArgumentException malformed) {
            throw invalid();
        }
    }

    private static boolean validHost(String host) {
        if (host.startsWith("[")) {
            int ipv4 = host.lastIndexOf(':') + 1;
            return host.indexOf('.') < 0
                    || DECIMAL_IPV4.matcher(host.substring(ipv4, host.length() - 1)).matches();
        }
        if (host.length() > 253) return false;
        if (host.matches("[0-9.]+")) return DECIMAL_IPV4.matcher(host).matches();
        String labels = host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
        return Arrays.stream(labels.split("\\.", -1))
                .allMatch(label -> DNS_LABEL.matcher(label).matches());
    }

    static ServerPresentation normalize(String address, List<Field> fields) {
        if (fields == null || fields.size() > 6) throw invalid();
        var labels = new HashSet<String>();
        var normalized = new ArrayList<Field>(fields.size());
        for (var field : fields) {
            if (field == null) throw invalid();
            String label = singleLine(field.label(), 64);
            String value = singleLine(field.value(), 256);
            if (!labels.add(label.toLowerCase(Locale.ROOT))) throw invalid();
            normalized.add(new Field(label, value));
        }
        return new ServerPresentation(address(address), normalized);
    }

    private static String singleLine(String value, int limit) {
        String text = InputText.text(value, limit, true, false);
        if (text.indexOf('\u2028') >= 0 || text.indexOf('\u2029') >= 0) throw invalid();
        return text;
    }

    static ServerPresentation from(ServerMapper.Presentation row) {
        return new ServerPresentation(
                row.connectionAddressOverride(), JSON.readValue(row.displayFields(), FIELDS));
    }

    String fieldsJson() {
        return JSON.writeValueAsString(displayFields);
    }

    private static ApiException invalid() {
        return new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
