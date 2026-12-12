package org.las.log.gateway.source;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import org.las.log.api.*;

/** Literal-only parsing: no DNS, ports, zone IDs or address-derived identity. */
public final class SourceAddress {
    private SourceAddress() { }
    public static String canonical(String value) {
        byte[] bytes=bytes(value);
        try { return InetAddress.getByAddress(bytes).getHostAddress(); }
        catch(UnknownHostException impossible) { throw new IllegalStateException(impossible); }
    }
    public static String masked(String value) {
        byte[] bytes=bytes(value);int prefix=bytes.length==4?24:48;
        Arrays.fill(bytes,prefix/8,bytes.length,(byte)0);
        try { return InetAddress.getByAddress(bytes).getHostAddress()+"/"+prefix; }
        catch(UnknownHostException impossible) { throw new IllegalStateException(impossible); }
    }
    private static byte[] bytes(String value) {
        if(value==null || value.length()>45 || value.isEmpty())invalid();
        if(value.indexOf(':')<0) {
            String[] parts=value.split("\\.",-1);if(parts.length!=4)invalid();byte[] result=new byte[4];
            for(int i=0;i<4;i++){String part=parts[i];if(!part.matches("0|[1-9][0-9]{0,2}"))invalid();int number=Integer.parseInt(part);if(number>255)invalid();result[i]=(byte)number;}
            return result;
        }
        if(!value.matches("[0-9a-fA-F:]+"))invalid();
        try { byte[] result=InetAddress.getByName(value).getAddress();if(result.length!=16)invalid();return result; }
        catch(UnknownHostException invalid) { throw new ApiException(ApiErrorCode.INVALID_REQUEST); }
    }
    private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
}
