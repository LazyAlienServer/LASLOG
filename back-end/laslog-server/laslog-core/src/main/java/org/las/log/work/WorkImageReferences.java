package org.las.log.work;

import java.net.URI;
import java.util.*;
import java.util.regex.Pattern;
import org.commonmark.node.*;
import org.commonmark.parser.Parser;
import org.las.log.api.*;

/** Extracts only real CommonMark image nodes; no rendering or remote fetching. */
public final class WorkImageReferences {
    private static final String UUID_TEXT="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private static final Pattern PATH=Pattern.compile("/api/v1/works/("+UUID_TEXT+")/files/("+UUID_TEXT+")/content");
    private final Parser parser=Parser.builder().build();
    private final URI origin;
    public WorkImageReferences(URI publicOrigin){
        if(publicOrigin==null||publicOrigin.getHost()==null||publicOrigin.getUserInfo()!=null||publicOrigin.getFragment()!=null
                ||!("https".equalsIgnoreCase(publicOrigin.getScheme())||"http".equalsIgnoreCase(publicOrigin.getScheme())))throw new IllegalArgumentException("Invalid public origin");
        origin=publicOrigin;
    }
    public Set<UUID> localImageIds(UUID workId,String normalizedBody){
        Objects.requireNonNull(workId);if(normalizedBody==null)return Set.of();
        var ids=new LinkedHashSet<UUID>();
        parser.parse(normalizedBody).accept(new AbstractVisitor(){@Override public void visit(Image image){
            UUID id=local(workId,image.getDestination());if(id!=null)ids.add(id);
            // An image's alt tree is text, not additional image uses.
        }});return Set.copyOf(ids);
    }
    private UUID local(UUID workId,String destination){
        URI uri;try{uri=URI.create(destination);}catch(IllegalArgumentException unsupported){return null;}
        if(uri.getUserInfo()!=null||uri.getFragment()!=null||uri.getRawAuthority()!=null&&!uri.isAbsolute())return null;
        if(uri.isAbsolute()&&(!"https".equalsIgnoreCase(uri.getScheme())||!sameOrigin(uri)))return null;
        if(!uri.isAbsolute()&&(uri.getRawAuthority()!=null||uri.getScheme()!=null))return null;
        String query=uri.getRawQuery();if(query!=null&&!query.equals("disposition=inline"))return null;
        var match=PATH.matcher(Objects.toString(uri.getRawPath(),""));if(!match.matches())return null;
        if(!UUID.fromString(match.group(1)).equals(workId))throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return UUID.fromString(match.group(2));
    }
    private boolean sameOrigin(URI uri){return origin.getScheme().equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null
            &&origin.getHost().equalsIgnoreCase(uri.getHost())&&port(origin)==port(uri);}
    private static int port(URI uri){return uri.getPort()!=-1?uri.getPort():"https".equalsIgnoreCase(uri.getScheme())?443:80;}
}
