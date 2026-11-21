package org.las.log.authorization;

import java.util.*;
import org.las.log.api.*;

/** Release definitions only. Runtime facts, operations and owning-domain restrictions are separate. */
public final class CapabilityCatalog {
    public static final String VERSION="t03-scoped-source-a1";
    public enum Source { BASELINE,MEMBERSHIP,SYSTEM_ROLE,SCOPED_ASSIGNMENT,VISITOR_ASSIGNMENT,SERVICE_ASSIGNMENT }
    public enum Scope { SELF,PLATFORM,SERVER,PROJECT,WORK,ANNOUNCEMENT,POLL }
    public enum Path { SELF,PLATFORM_ADMIN,VISITOR,MEMBERSHIP_PENDING,SERVER_CREATE,SERVER_PLATFORM_ADMIN,SERVER_ADMIN,SERVER_PARTICIPANT,SERVER_APPLICATION,SERVER_SELF,PROJECT_ADMIN,PROJECT_SELF,PROJECT_OWNER,PROJECT_PLATFORM_ADMIN,PROJECT_READ,PROJECT_CREATE,WORK_CREATE,WORK_OWNER,WORK_SELF,WORK_PLATFORM_ADMIN,PROJECT_WORK }
    public record Definition(String key,Source source,Scope scopeType,boolean visitorGrantable,boolean delegable,
                             Path path,boolean implemented,List<String> requiredCapabilities,List<String> remainingChecks) {
        public Definition {requiredCapabilities=List.copyOf(requiredCapabilities);remainingChecks=List.copyOf(remainingChecks);}
    }
    private static final Map<String,Definition> DEFINITIONS;
    static {
        var rows=new LinkedHashMap<String,Definition>();
        for(String key:List.of("profile.self.read","profile.self.update","notification.self.read","notification.self.preferences.update","authorization.self.explain","session.self.manage","minecraft.identity_link.self.manage"))
            add(rows,new Definition(key,Source.BASELINE,Scope.SELF,false,false,Path.SELF,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION")));
        for(String key:List.of("platform.announcement.manage","platform.poll.manage","platform.invitation.manage","platform.visitor_access.manage","platform.membership.manage","platform.access_suspension.manage","platform.administrator.manage","platform.authorization.explain","platform.audit.export","platform.gateway.manage","minecraft.authentication_route.change"))
            add(rows,new Definition(key,Source.SYSTEM_ROLE,Scope.PLATFORM,false,false,Path.PLATFORM_ADMIN,true,List.of(),
                    key.equals("platform.authorization.explain")?List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION"):
                        List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("platform.minecraft_connection.manage",Source.SYSTEM_ROLE,Scope.PLATFORM,false,false,Path.PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_SPECIFIC_PASSWORD","SPECIFIC_REASON","CONFIRMATION_VERSION_AUDIT","EXACT_CONNECTION_OWNER")));
        add(rows,new Definition("platform.minecraft_source.investigate",Source.SYSTEM_ROLE,Scope.PLATFORM,false,false,Path.PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_SPECIFIC_PASSWORD","SPECIFIC_REASON","EXPLICIT_CONFIRMATION","REQUIRED_SUCCESS_AND_DENIAL_AUDIT","EXACT_RETAINED_EVIDENCE")));
        visitor(rows,"server.content.read",Scope.SERVER);visitor(rows,"project.content.read",Scope.PROJECT);visitor(rows,"work.read",Scope.WORK);
        visitor(rows,"announcement.read",Scope.ANNOUNCEMENT);visitor(rows,"poll.read",Scope.POLL);visitor(rows,"poll.vote",Scope.POLL);visitor(rows,"server.access.qualify",Scope.SERVER);
        add(rows,new Definition("platform.content.read",Source.MEMBERSHIP,Scope.PLATFORM,false,false,Path.MEMBERSHIP_PENDING,false,List.of(),List.of("DOMAIN_IMPLEMENTATION","OPERATION_VALIDATION")));
        add(rows,new Definition("project.create",Source.MEMBERSHIP,Scope.PLATFORM,false,false,Path.PROJECT_CREATE,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("project.announcement.manage","project.poll.manage","project.member.manage","project.role_assignment.manage","project.profile.update"))add(rows,new Definition(key,Source.SCOPED_ASSIGNMENT,Scope.PROJECT,false,true,Path.PROJECT_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("project.member_invitation.respond","project.membership.leave"))add(rows,new Definition(key,Source.BASELINE,Scope.PROJECT,false,false,Path.PROJECT_SELF,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("project.role_definition.manage","project.administrator.manage","project.owner.manage"))add(rows,new Definition(key,Source.SCOPED_ASSIGNMENT,Scope.PROJECT,false,false,Path.PROJECT_OWNER,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("project.visibility.manage","project.visitor_admission.manage","project.lifecycle.archive","project.lifecycle.restore","project.deletion.request","project.deletion.cancel"))add(rows,new Definition(key,Source.SCOPED_ASSIGNMENT,Scope.PROJECT,false,false,Path.PROJECT_OWNER,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("project.deletion.hold","project.suspension.manage"))add(rows,new Definition(key,Source.SYSTEM_ROLE,Scope.PROJECT,false,false,Path.PROJECT_PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("project.audit.read",Source.SCOPED_ASSIGNMENT,Scope.PROJECT,false,false,Path.PROJECT_READ,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION")));
        add(rows,new Definition("work.create",Source.MEMBERSHIP,Scope.PLATFORM,false,false,Path.WORK_CREATE,true,List.of(),workChecks("work.create")));
        for(String key:List.of("work.edit","work.publish","work.archive","work.visibility.manage","work.visitor_admission.manage","work.attribution.manage","work.draft.delete","work.deletion.request","work.deletion.cancel"))add(rows,new Definition(key,Source.BASELINE,Scope.WORK,false,false,Path.WORK_OWNER,true,List.of(),workChecks(key)));
        for(String key:List.of("work.attribution.respond","work.attribution.withdraw"))add(rows,new Definition(key,Source.BASELINE,Scope.WORK,false,false,Path.WORK_SELF,true,List.of(),workChecks(key)));
        add(rows,new Definition("work.deletion.hold",Source.SYSTEM_ROLE,Scope.WORK,false,false,Path.WORK_PLATFORM_ADMIN,true,List.of(),workChecks("work.deletion.hold")));
        for(String key:List.of("project.work.create","project.work.edit","project.work.publish","project.work.archive","project.work.attribution.manage","project.work.draft.delete"))add(rows,new Definition(key,Source.SCOPED_ASSIGNMENT,Scope.PROJECT,false,true,Path.PROJECT_WORK,true,List.of(),workChecks(key)));
        for(String key:List.of("project.work.deletion.request","project.work.deletion.cancel"))add(rows,new Definition(key,Source.SCOPED_ASSIGNMENT,Scope.PROJECT,false,false,Path.PROJECT_OWNER,true,List.of(),workChecks(key)));
        add(rows,new Definition("server.create",Source.SYSTEM_ROLE,Scope.PLATFORM,false,false,Path.SERVER_CREATE,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.administrator.manage",Source.SYSTEM_ROLE,Scope.SERVER,false,false,Path.SERVER_PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("server.lifecycle.archive","server.lifecycle.restore"))add(rows,new Definition(key,Source.SYSTEM_ROLE,Scope.SERVER,false,false,Path.SERVER_PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("server.deletion.request","server.deletion.cancel","server.deletion.hold"))add(rows,new Definition(key,Source.SYSTEM_ROLE,Scope.SERVER,false,false,Path.SERVER_PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        for(String key:List.of("server.announcement.manage","server.poll.manage","server.profile.update","server.rules.manage","server.resources.manage","server.application_intake.manage","server.whitelist_application.review","server.whitelist_entitlement.grant"))add(rows,new Definition(key,Source.SCOPED_ASSIGNMENT,Scope.SERVER,false,false,Path.SERVER_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.whitelist_entitlement.remove",Source.SCOPED_ASSIGNMENT,Scope.SERVER,false,false,Path.SERVER_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","OPERATION_SPECIFIC_PASSWORD","CONFIRMATION_VERSION_AUDIT")));
        add(rows,new Definition("server.session.read",Source.SCOPED_ASSIGNMENT,Scope.SERVER,false,false,Path.SERVER_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION")));
        add(rows,new Definition("server.session.end",Source.SCOPED_ASSIGNMENT,Scope.SERVER,false,false,Path.SERVER_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_SPECIFIC_PASSWORD","SPECIFIC_REASON","CONFIRMATION_VERSION_AUDIT","EXACT_NATIVE_ARRIVAL_CLAIM")));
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
        add(rows,new Definition("platform.security_investigation.read",Source.SYSTEM_ROLE,Scope.PLATFORM,false,false,Path.PLATFORM_ADMIN,true,List.of(),List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_SPECIFIC_PASSWORD","SPECIFIC_REASON","EXPLICIT_CONFIRMATION","REQUIRED_SUCCESS_AND_DENIAL_AUDIT","EXACT_RETAINED_EVIDENCE")));
        for(var definition:rows.values())for(String dependency:definition.requiredCapabilities())if(!rows.containsKey(dependency) || dependency.equals(definition.key()))throw new IllegalStateException("Invalid capability dependency");
        DEFINITIONS=Collections.unmodifiableMap(rows);
    }
    private static List<String> workChecks(String key){return key.endsWith("deletion.request")?List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT","OPERATION_SPECIFIC_PASSWORD"):List.of("CURRENT_STATE_ON_EXECUTION","OPERATION_VALIDATION","CONFIRMATION_VERSION_AUDIT");}
    private static void visitor(Map<String,Definition> rows,String key,Scope scope){add(rows,new Definition(key,Source.VISITOR_ASSIGNMENT,scope,true,false,Path.VISITOR,true,
        key.equals("poll.vote")?List.of("poll.read"):List.of(),key.equals("server.access.qualify")?List.of("CURRENT_STATE_ON_EXECUTION","RESOURCE_ELIGIBILITY","WHITELIST_CONNECTION_CHECKS"):
            List.of("CURRENT_STATE_ON_EXECUTION","RESOURCE_ELIGIBILITY","OPERATION_VALIDATION")));}
    private static void add(Map<String,Definition> rows,Definition definition){if(rows.putIfAbsent(definition.key(),definition)!=null)throw new IllegalStateException("Duplicate capability");}
    public static List<Definition> definitions(){return List.copyOf(DEFINITIONS.values());}
    public static Definition require(String key){var definition=DEFINITIONS.get(key);if(definition==null)throw new ApiException(ApiErrorCode.INVALID_REQUEST);return definition;}
    private CapabilityCatalog() { }
}
