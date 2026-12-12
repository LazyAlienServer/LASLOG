package org.las.log.api;

import java.util.*;

/** Fixed per-detail bit positions; never an authorization or numeric business revision. */
public final class TextRepresentation {
    public static final List<String> APPLICATION=List.of("statement","review.note"),ENTITLEMENT=List.of("grant.reason","ending.reason","invitation.reason"),BAN=List.of("reason","endingReason"),APPEAL=List.of("statement","note");
    private TextRepresentation() { }
    public static String etag(String revision,List<String> expired,List<String> fields){long mask=0;for(String field:expired){int bit=fields.indexOf(field);if(bit<0)throw new IllegalArgumentException("Unknown expired text field");mask|=1L<<bit;}return "\"v"+new ResourceVersion(Long.parseLong(revision)).wireValue()+(mask==0?"":"-text"+Long.toHexString(mask))+"\"";}
    public static void require(String header,long revision,List<String> expired,List<String> fields){ResourceVersion.requireRepresentation(header,etag(Long.toString(revision),expired,fields));}
}
