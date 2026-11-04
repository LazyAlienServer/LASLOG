package org.las.log.authorization;

import java.util.*;
import org.las.log.api.*;

/** Release definitions only. Runtime facts, operations and owning-domain restrictions are separate. */
public final class CapabilityCatalog {
    public static final String VERSION="w09-a1";
    public enum Source { BASELINE,MEMBERSHIP,SYSTEM_ROLE,SCOPED_ASSIGNMENT,VISITOR_ASSIGNMENT,SERVICE_ASSIGNMENT }
    public enum Scope { SELF,PLATFORM,SERVER,PROJECT,WORK,ANNOUNCEMENT,POLL }
    public enum Path { SELF,PLATFORM_ADMIN,VISITOR,MEMBERSHIP_PENDING,SERVER_CREATE,SERVER_PLATFORM_ADMIN,SERVER_ADMIN,SERVER_PARTICIPANT,SERVER_APPLICATION,SERVER_SELF }
    public record Definition(String key,Source source,Scope scopeType,boolean visitorGrantable,boolean delegable,
                             Path path,boolean implemented,List<String> requiredCapabilities,List<String> remainingChecks) {
        public Definition {requiredCapabilities=List.copyOf(requiredCapabilities);remainingChecks=List.copyOf(remainingChecks);}
    }
    private static final Map<String,Definition> DEFINITIONS;
    static {
        var rows=new LinkedHashMap<String,Definition>();
        for(String key:List.of("profile.self.read","profile.self.update","notification.self.read","notification.self.preferences.update","authorization.self.explain"))
            add(rows,new Definition(key,Source.BASELINE,Scope.SELF,false,false,Path.SELF,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION")));
        for(String key:List.of("platform.invitation.manage","platform.visitor_access.manage","platform.membership.manage","platform.access_suspension.manage","platform.administrator.manage","platform.authorization.explain","platform.audit.export","platform.gateway.manage"))
            add(rows,new Definition(key,Source.SYSTEM_ROLE,Scope.PLATFORM,false,false,Path.PLATFORM_ADMIN,true,List.of(),
                    key.equals("platform.authorization.explain")?List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION"):
                        List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        visitor(rows,"server.content.read",Scope.SERVER);visitor(rows,"project.content.read",Scope.PROJECT);visitor(rows,"work.read",Scope.WORK);
        visitor(rows,"announcement.read",Scope.ANNOUNCEMENT);visitor(rows,"poll.read",Scope.POLL);visitor(rows,"poll.vote",Scope.POLL);visitor(rows,"server.access.qualify",Scope.SERVER);
        for(String key:List.of("platform.content.read","project.create"))add(rows,new Definition(key,Source.MEMBERSHIP,Scope.PLATFORM,false,false,Path.MEMBERSHIP_PENDING,false,List.of(),List.of("DOMAIN_IMPLEMENTATION","OPERATION_VALIDATION")));
        add(rows,new Definition("server.create",Source.SYSTEM_ROLE,Scope.PLATFORM,false,false,Path.SERVER_CREATE,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.administrator.manage",Source.SYSTEM_ROLE,Scope.SERVER,false,false,Path.SERVER_PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("server.lifecycle.archive","server.lifecycle.restore"))add(rows,new Definition(key,Source.SYSTEM_ROLE,Scope.SERVER,false,false,Path.SERVER_PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("server.deletion.request","server.deletion.cancel","server.deletion.hold"))add(rows,new Definition(key,Source.SYSTEM_ROLE,Scope.SERVER,false,false,Path.SERVER_PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("server.profile.update","server.rules.manage","server.resources.manage","server.application_intake.manage","server.whitelist_application.review","server.whitelist_entitlement.grant"))add(rows,new Definition(key,Source.SCOPED_ASSIGNMENT,Scope.SERVER,false,false,Path.SERVER_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.whitelist_entitlement.remove",Source.SCOPED_ASSIGNMENT,Scope.SERVER,false,false,Path.SERVER_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.rules.self.accept",Source.BASELINE,Scope.SERVER,false,false,Path.SERVER_PARTICIPANT,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CURRENT_RULES_VERSION","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.whitelist.apply",Source.MEMBERSHIP,Scope.SERVER,false,false,Path.SERVER_APPLICATION,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CURRENT_RULES_VERSION","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.whitelist.renew",Source.MEMBERSHIP,Scope.SERVER,false,false,Path.SERVER_APPLICATION,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CURRENT_RULES_VERSION","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.relationship.self.read",Source.BASELINE,Scope.SERVER,false,false,Path.SERVER_SELF,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION")));
        add(rows,new Definition("server.whitelist.withdraw",Source.BASELINE,Scope.SERVER,false,false,Path.SERVER_SELF,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.whitelist.surrender",Source.BASELINE,Scope.SERVER,false,false,Path.SERVER_SELF,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.whitelist_entitlement.extend",Source.SCOPED_ASSIGNMENT,Scope.SERVER,false,false,Path.SERVER_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.whitelist_cooldown.end",Source.SYSTEM_ROLE,Scope.SERVER,false,false,Path.SERVER_PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("server.ban.manage","server.ban_appeal.review"))add(rows,new Definition(key,Source.SCOPED_ASSIGNMENT,Scope.SERVER,false,false,Path.SERVER_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.ban_appeal.submit",Source.BASELINE,Scope.SERVER,false,false,Path.SERVER_SELF,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        for(var definition:rows.values())for(String dependency:definition.requiredCapabilities())if(!rows.containsKey(dependency) || dependency.equals(definition.key()))throw new IllegalStateException("Invalid capability dependency");
        DEFINITIONS=Collections.unmodifiableMap(rows);
    }
    private static void visitor(Map<String,Definition> rows,String key,Scope scope){add(rows,new Definition(key,Source.VISITOR_ASSIGNMENT,scope,true,false,Path.VISITOR,true,
        key.equals("poll.vote")?List.of("poll.read"):List.of(),key.equals("server.access.qualify")?List.of("CURRENT_STATE_ON_EXECUTION","RESOURCE_ELIGIBILITY","WHITELIST_CONNECTION_CHECKS"):
            List.of("CURRENT_STATE_ON_EXECUTION","RESOURCE_ELIGIBILITY","OPERATION_VALIDATION")));}
    private static void add(Map<String,Definition> rows,Definition definition){if(rows.putIfAbsent(definition.key(),definition)!=null)throw new IllegalStateException("Duplicate capability");}
    public static List<Definition> definitions(){return List.copyOf(DEFINITIONS.values());}
    public static Definition require(String key){var definition=DEFINITIONS.get(key);if(definition==null)throw new ApiException(ApiErrorCode.INVALID_REQUEST);return definition;}
    private CapabilityCatalog() { }
}
