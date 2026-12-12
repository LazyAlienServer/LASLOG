package org.las.log.platform.recovery;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.json.JsonMapper;

/** Native Windows token check and dedicated pre-provisioned Event Log. No HTTP, passwords or privilege auto-provisioning. */
public final class WindowsHostSecurity implements HostSecurity {
    private final String operator;
    private final JsonMapper json=JsonMapper.builder().build();
    public WindowsHostSecurity() {operator=run("""
            $identity=[System.Security.Principal.WindowsIdentity]::GetCurrent();
            $principal=New-Object System.Security.Principal.WindowsPrincipal($identity);
            $admin=$principal.IsInRole([System.Security.Principal.WindowsBuiltInRole]::Administrator);
            $group=$false;
            try {$sid=([System.Security.Principal.NTAccount]::new($env:COMPUTERNAME,'laslog-recovery')).Translate([System.Security.Principal.SecurityIdentifier]);$group=$principal.IsInRole($sid)} catch {};
            if(-not ($admin -or $group)){throw 'Host authorization required'};
            $identity.User.Value+'|'+$identity.Name
            """);if(!operator.matches("S-[0-9-]+\\|[^\\r\\n]{1,200}"))throw new IllegalStateException("Invalid host identity");}
    @Override public String operator(){return operator;}
    @Override public String append(Evidence evidence) {
        if(!operator.equals(evidence.operator()))throw new IllegalArgumentException("Host identity mismatch");
        String message=json.writeValueAsString(Map.of("operationId",evidence.operationId().toString(),"claimId",evidence.claimId().toString(),
                "phase",evidence.phase(),"operator",operator,"issuer",evidence.issuer(),"subject",String.valueOf(evidence.subject()),
                "target",String.valueOf(evidence.target()),"reason",evidence.reason()));
        String encoded=Base64.getEncoder().encodeToString(message.getBytes(StandardCharsets.UTF_8));
        return run("""
                $source='LASLOG-Recovery';$logName='LASLOG-Recovery';
                if(-not [System.Diagnostics.EventLog]::SourceExists($source)){throw 'Dedicated recovery Event Log source is not provisioned'};
                if([System.Diagnostics.EventLog]::LogNameFromSourceName($source,'.') -ne $logName){throw 'Unexpected recovery Event Log'};
                $configuration=[System.Diagnostics.Eventing.Reader.EventLogConfiguration]::new($logName);
                if(-not $configuration.IsEnabled -or $configuration.LogMode -eq [System.Diagnostics.Eventing.Reader.EventLogMode]::Circular){throw 'Protected recovery log must retain or archive, never overwrite'};
                $descriptor=[System.Security.AccessControl.CommonSecurityDescriptor]::new($false,$false,$configuration.SecurityDescriptor);
                if($null -eq $descriptor.DiscretionaryAcl){throw 'Recovery log has no protected DACL'};
                $trusted=@('S-1-5-18','S-1-5-32-544');$recoverySid=$null;
                try {$recoverySid=([System.Security.Principal.NTAccount]::new($env:COMPUTERNAME,'laslog-recovery')).Translate([System.Security.Principal.SecurityIdentifier]).Value} catch {};
                foreach($ace in $descriptor.DiscretionaryAcl){
                    if($ace -isnot [System.Security.AccessControl.CommonAce]){throw 'Unsupported recovery log ACL'};
                    if($ace.AceQualifier -eq [System.Security.AccessControl.AceQualifier]::AccessAllowed){
                        $sid=$ace.SecurityIdentifier.Value;
                        if($trusted -notcontains $sid -and ($null -eq $recoverySid -or $sid -ne $recoverySid)){throw 'Unexpected recovery log principal'};
                        if($sid -eq $recoverySid -and ($ace.AccessMask -band (-bnot 3)) -ne 0){throw 'Recovery group may only read and append'};
                    }
                };
                $configuration.Dispose();
                $message=[System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('%s'));
                $log=New-Object System.Diagnostics.EventLog($logName,'.',$source);
                $log.WriteEntry($message,[System.Diagnostics.EventLogEntryType]::Information,1101);
                $found=$null;for($i=$log.Entries.Count-1;$i -ge [Math]::Max(0,$log.Entries.Count-100);$i--){
                    $entry=$log.Entries[$i];if($entry.Source -eq $source -and $entry.Message -eq $message){$found=$entry;break}
                };
                if($null -eq $found){throw 'Recovery Event Log readback failed'};
                $receipt='windows-event:'+ $found.Index + ':' + $found.TimeGenerated.ToUniversalTime().Ticks;$log.Dispose();$receipt
                """.formatted(encoded));
    }
    private static String run(String script) {
        if(!System.getProperty("os.name").startsWith("Windows"))throw new IllegalStateException("This host adapter supports Windows only");
        var executable=Path.of(System.getenv("SystemRoot"),"System32","WindowsPowerShell","v1.0","powershell.exe").toAbsolutePath();
        String command="$ErrorActionPreference='Stop';[Console]::OutputEncoding=[System.Text.UTF8Encoding]::new($false);"+script;
        try {
            var process=new ProcessBuilder(executable.toString(),"-NoProfile","-NonInteractive","-EncodedCommand",
                    Base64.getEncoder().encodeToString(command.getBytes(StandardCharsets.UTF_16LE))).start();
            if(!process.waitFor(15,TimeUnit.SECONDS)){process.destroyForcibly();throw new IllegalStateException("Host operation timed out");}
            byte[] out=process.getInputStream().readNBytes(4097);process.getErrorStream().readNBytes(4097);
            if(process.exitValue()!=0 || out.length>4096)throw new IllegalStateException("Host authorization or protected audit unavailable");
            return new String(out,StandardCharsets.UTF_8).trim();
        }catch(java.io.IOException failure){throw new IllegalStateException("Host operation unavailable");}
        catch(InterruptedException failure){Thread.currentThread().interrupt();throw new IllegalStateException("Host operation interrupted");}
    }
}
