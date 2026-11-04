package org.las.log.platform.governance;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;

/** Database-installed domains and supplied owners must agree; missing cleanup can never become an empty preview. */
public final class PlatformResponsibilityRegistry {
    private final GovernanceMapper mapper;
    private final Map<String,PlatformResponsibilityParticipant> participants;
    public PlatformResponsibilityRegistry(GovernanceMapper mapper,List<PlatformResponsibilityParticipant> supplied) {
        this.mapper=mapper;
        var accepted=new java.util.TreeMap<String,PlatformResponsibilityParticipant>();
        for(var participant:supplied) {
            if(participant.domain()==null || !participant.domain().matches("[a-z][a-z0-9_-]{0,47}") || participant.domain().equals("platform")
                    || accepted.putIfAbsent(participant.domain(),participant)!=null)unavailable();
        }
        participants=Map.copyOf(accepted);validate();
    }
    public List<PlatformResponsibilityParticipant.Impact> preview(UUID principal,PlatformAdministratorService.AccessAction action) {
        validate();var result=new java.util.ArrayList<PlatformResponsibilityParticipant.Impact>();
        for(var domain:participants.keySet().stream().sorted().toList()) {
            var impacts=participants.get(domain).preview(principal,action);
            if(impacts==null || impacts.size()>1000)unavailable();
            for(var impact:impacts) {
                if(impact==null || !domain.equals(impact.domain()) || impact.resourceId()==null || impact.effect()==null
                        || !impact.effect().matches("[A-Z][A-Z0-9_]{0,47}") || impact.version()==null
                        || !impact.version().matches("0|[1-9][0-9]{0,18}"))unavailable();
                try{Long.parseLong(impact.version());}catch(NumberFormatException invalid){unavailable();}
                result.add(impact);
            }
        }
        if(result.size()>1000 || result.stream().map(i->i.domain()+":"+i.resourceId()+":"+i.effect()).distinct().count()!=result.size())unavailable();
        return result.stream().sorted(java.util.Comparator.comparing(PlatformResponsibilityParticipant.Impact::domain)
                .thenComparing(i->i.resourceId().toString()).thenComparing(PlatformResponsibilityParticipant.Impact::effect)).toList();
    }
    public List<String> domains(){validate();return participants.keySet().stream().sorted().toList();}
    public Set<UUID> apply(UUID principal,PlatformAdministratorService.AccessAction action,List<PlatformResponsibilityParticipant.Impact> expected) {
        if(!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())unavailable();
        validate();if(!preview(principal,action).equals(expected))unavailable();var recipients=new java.util.TreeSet<UUID>();
        for(var domain:participants.keySet().stream().sorted().toList()) {
            var owned=expected.stream().filter(i->i.domain().equals(domain)).toList();
            var notified=participants.get(domain).apply(principal,action,owned);
            if(notified==null || notified.size()>1000 || notified.stream().anyMatch(java.util.Objects::isNull))unavailable();
            recipients.addAll(notified);
        }
        if(recipients.size()>1000)unavailable();
        if(action==PlatformAdministratorService.AccessAction.DEMOTE && !preview(principal,action).isEmpty())unavailable();
        return Set.copyOf(recipients);
    }
    private void validate(){if(!Set.copyOf(mapper.responsibilityDomains()).equals(participants.keySet()))unavailable();}
    private static void unavailable(){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
}
