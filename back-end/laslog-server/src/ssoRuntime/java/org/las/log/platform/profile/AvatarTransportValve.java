package org.las.log.platform.profile;

import java.io.IOException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ValveBase;
import org.apache.coyote.ActionCode;

/** Servlet completion alone can flush pending data; abort the Tomcat stream on timeout instead. */
final class AvatarTransportValve extends ValveBase {
    private static final String RESPONSE=AvatarTransportValve.class.getName();
    AvatarTransportValve() { super(true); }

    @Override public void invoke(Request request,Response response) throws IOException,ServletException {
        String path=request.getRequestURI();
        if("GET".equals(request.getMethod()) && (path.endsWith("/avatar") || path.endsWith("/thumbnail"))) {
            request.setAttribute(RESPONSE,response.getCoyoteResponse());
        }
        getNext().invoke(request,response);
    }

    static org.apache.coyote.Response transport(HttpServletRequest request) {
        return (org.apache.coyote.Response)request.getAttribute(RESPONSE);
    }
    static void abort(org.apache.coyote.Response transport,IOException cause) {
        transport.action(ActionCode.CLOSE_NOW,cause);
    }
}
