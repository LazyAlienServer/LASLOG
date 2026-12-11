package org.las.log.project;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes=LasLogApplication.class)
@Testcontainers
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class ProjectReadIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> PG=new PostgreSQLContainer<>("postgres:18.4-alpine");
    @Autowired JdbcClient jdbc; @Autowired EntryMapper entry; @Autowired AuthorizationFactsMapper facts;
    @Autowired SessionCustodyMapper custody; @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions; @Autowired ProjectMapper mapper;
    ProjectQueryService service; TimeAuthority time; SessionTokenCustody sessions; Instant now; MutableClock wall;
    UUID ownerId,readerId; EntryActor owner,reader;
    @BeforeEach void setup(){
        wall=new MutableClock();time=new TimeAuthority(wall,()->Duration.between(wall.origin,wall.current).toNanos());now=time.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var keys=new SecurityStateProperties(true,"fixture",Map.of("fixture","AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions=new SessionTokenCustody(custody,keys.cipher(),transactions,time);sessions.start();
        ownerId=UUID.randomUUID();readerId=UUID.randomUUID();owner=actor(ownerId);reader=actor(readerId);
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        var access=new SsoAccessObservationService(id->new SsoAccessState("project-read",SsoAccessState.Decision.ALLOWED,SsoAccessState.Reason.ACTIVE,1,time.instant()),observations,"https://auth.example",time,null);
        service=new ProjectQueryService(mapper,entry,facts,sessions,access,time,new ProtectedCursor(keys,time),"https://auth.example");
    }
    EntryActor actor(UUID id){UUID subject=UUID.randomUUID();entry.ensurePrincipal(new EntryMapper.Principal(id,"https://auth.example",subject,false));entry.insertProfile(id,now,true);org.las.log.test.PeopleFixtures.ready(jdbc,id);var handle=sessions.establishInitial(UUID.randomUUID().toString(),"https://auth.example",subject,"sid-"+UUID.randomUUID(),now.plusSeconds(1800),now.plusSeconds(3600),"las-sso","fixture",new TokenSnapshot(new TokenSnapshot.Token("access",now,now.plusSeconds(900)),null,Set.of()));return new EntryActor("https://auth.example",subject,handle);}
    UUID project(String name,String visibility){UUID id=UUID.randomUUID();jdbc.sql("INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:id,:name,:visibility,:at,:at)").param("id",id).param("name",name).param("visibility",visibility).param("at",now.atOffset(ZoneOffset.UTC)).update();UUID membership=UUID.randomUUID();jdbc.sql("INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)").param("m",membership).param("p",id).param("u",ownerId).param("at",now.atOffset(ZoneOffset.UTC)).update();jdbc.sql("INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,:at)").param("p",id).param("u",ownerId).param("at",now.atOffset(ZoneOffset.UTC)).update();return id;}
    @Test void equallyAuthorizedProjectsWithSameCreationTimeRemainDistinctAcrossCursorPages(){
        UUID one=project("Same-time first project","PROJECT_PRIVATE"),two=project("Same-time second project","PROJECT_PRIVATE");
        var expected=new ArrayList<>(List.of(one,two));expected.sort(Comparator.comparing(UUID::toString).reversed());
        var together=service.list(owner,"MINE",20,null);
        assertThat(together.items()).extracting(ProjectQueryService.Summary::projectId).containsExactlyElementsOf(expected);
        assertThat(together.nextCursor()).isNull();
        var first=service.list(owner,"MINE",1,null);
        assertThat(first.items()).extracting(ProjectQueryService.Summary::projectId).containsExactly(expected.getFirst());
        assertThat(first.nextCursor()).isNotBlank();
        var second=service.list(owner,"MINE",1,first.nextCursor());
        assertThat(second.items()).extracting(ProjectQueryService.Summary::projectId).containsExactly(expected.getLast());
        assertThat(second.nextCursor()).isNull();
        assertThat(first.items().getFirst().createdAt()).isEqualTo(second.items().getFirst().createdAt());
        assertThat(service.authority(owner,one).relationship()).isEqualTo("OWNER");
        assertThat(service.authority(owner,two).relationship()).isEqualTo("OWNER");
    }
    @Test void publicMemberReadDoesNotDisclosePrivateProjectOrManagementRoster(){
        UUID visible=project("Member-visible discovery project","MEMBER_VISIBLE"),hidden=project("Private undisclosed project","PROJECT_PRIVATE");
        assertThat(service.list(reader,"READABLE",20,null).items()).extracting(ProjectQueryService.Summary::projectId).contains(visible).doesNotContain(hidden);
        assertThat(service.authority(reader,visible).readable()).isTrue();
        assertThatThrownBy(()->service.authority(reader,hidden)).isInstanceOf(ApiException.class).satisfies(e->assertThat(((ApiException)e).code()).isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
        assertThatThrownBy(()->service.members(reader,visible,20,null)).isInstanceOf(ApiException.class).satisfies(e->assertThat(((ApiException)e).code()).isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
        assertThat(service.members(owner,hidden,20,null).items()).extracting(ProjectQueryService.Member::principalId).containsExactly(ownerId);
    }
    @Test void visitorGrantAndAdmissionAreIndependentAndSuspensionOverridesBoth(){
        UUID id=project("Visitor admission project","PROJECT_PRIVATE");jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id").param("id",readerId).update();
        jdbc.sql("INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,'ACTIVE')").param("a",UUID.randomUUID()).param("u",readerId).param("p",id).param("at",now.atOffset(ZoneOffset.UTC)).update();
        assertThat(service.list(reader,"READABLE",20,null).items()).extracting(ProjectQueryService.Summary::projectId).doesNotContain(id);
        jdbc.sql("UPDATE laslog.projects SET visitor_admission=true WHERE project_id=:id").param("id",id).update();
        assertThat(service.authority(reader,id).relationship()).isEqualTo("READER");
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:id").param("id",id).update();
        assertThat(service.list(reader,"READABLE",20,null).items()).extracting(ProjectQueryService.Summary::projectId).doesNotContain(id);
        assertThatThrownBy(()->service.authority(reader,id)).isInstanceOf(ApiException.class);
        assertThat(service.authority(owner,id).owner()).isTrue();assertThat(service.authority(owner,id).mutable()).isFalse();
    }
    @Test void promotionKeepsIndependentPrivateReadButNeverProjectMembershipOrManagement(){
        UUID id=project("Promoted independent reader project","PROJECT_PRIVATE");jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id").param("id",readerId).update();
        jdbc.sql("UPDATE laslog.projects SET visitor_admission=true WHERE project_id=:id").param("id",id).update();
        jdbc.sql("INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,:until,'ACTIVE')").param("a",UUID.randomUUID()).param("u",readerId).param("p",id).param("at",now.atOffset(ZoneOffset.UTC)).param("until",now.plusSeconds(10).atOffset(ZoneOffset.UTC)).update();
        assertThat(service.authority(reader,id).relationship()).isEqualTo("READER");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=true WHERE principal_id=:id").param("id",readerId).update();
        assertThat(service.authority(reader,id).relationship()).isEqualTo("READER");
        assertThat(service.list(reader,"READABLE",100,null).items()).extracting(ProjectQueryService.Summary::projectId).contains(id);
        assertThat(service.list(reader,"MINE",100,null).items()).extracting(ProjectQueryService.Summary::projectId).doesNotContain(id);
        assertThat(service.list(reader,"MANAGEABLE",100,null).items()).extracting(ProjectQueryService.Summary::projectId).doesNotContain(id);
        wall.current=now.plusSeconds(10);
        assertThatThrownBy(()->service.authority(reader,id)).isInstanceOf(ApiException.class);
        assertThat(service.list(reader,"READABLE",100,null).items()).extracting(ProjectQueryService.Summary::projectId).doesNotContain(id);
    }
    @Test void administratorExpiryEndsManagementWithoutEndingIndependentMemberRead(){
        UUID id=project("Expiring administrator project","PROJECT_PRIVATE");jdbc.sql("INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)").param("m",UUID.randomUUID()).param("p",id).param("u",readerId).param("at",now.atOffset(ZoneOffset.UTC)).update();
        jdbc.sql("INSERT INTO laslog.project_administrator_capabilities VALUES(:p,'project.member.manage')").param("p",id).update();
        jdbc.sql("INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at,expires_at) VALUES(:a,:p,:u,:at,:until)").param("a",UUID.randomUUID()).param("p",id).param("u",readerId).param("at",now.atOffset(ZoneOffset.UTC)).param("until",now.plusSeconds(10).atOffset(ZoneOffset.UTC)).update();
        assertThat(service.authority(reader,id).memberManage()).isTrue();
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:p").param("p",id).update();
        assertThat(service.authority(reader,id).memberManage()).isTrue();assertThat(service.authority(reader,id).mutable()).isFalse();
        assertThat(service.members(reader,id,100,null).items()).extracting(ProjectQueryService.Member::principalId).contains(readerId);
        wall.current=now.plusSeconds(10);
        assertThat(service.authority(reader,id).relationship()).isEqualTo("MEMBER");
        assertThatThrownBy(()->service.members(reader,id,100,null)).isInstanceOf(ApiException.class);
    }
    @Test void expiringPeekCannotPublishNextCursorWhenGrantEndsAtActualCommit(){
        UUID first=project("Indefinite first-page project","PROJECT_PRIVATE"),peek=project("Expiring next-page project","PROJECT_PRIVATE");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id").param("id",readerId).update();
        jdbc.sql("UPDATE laslog.projects SET visitor_admission=true WHERE project_id IN(:first,:peek)").param("first",first).param("peek",peek).update();
        jdbc.sql("UPDATE laslog.projects SET created_at=:at WHERE project_id=:id").param("at",now.plusSeconds(1).atOffset(ZoneOffset.UTC)).param("id",first).update();
        Instant expires=now.plusSeconds(10);
        jdbc.sql("INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,'ACTIVE')").param("a",UUID.randomUUID()).param("u",readerId).param("p",first).param("at",now.atOffset(ZoneOffset.UTC)).update();
        jdbc.sql("INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,:until,'ACTIVE')").param("a",UUID.randomUUID()).param("u",readerId).param("p",peek).param("at",now.atOffset(ZoneOffset.UTC)).param("until",expires.atOffset(ZoneOffset.UTC)).update();
        // Warm actual SSO evidence before arming: its publication transaction is not the read commit.
        var before=service.list(reader,"READABLE",1,null);
        assertThat(before.items()).extracting(ProjectQueryService.Summary::projectId).containsExactly(first);
        assertThat(before.nextCursor()).isNotBlank();
        wall.advanceAtNextCommit=expires;
        assertThatThrownBy(()->service.list(reader,"READABLE",1,null)).isInstanceOf(ApiException.class)
                .satisfies(failure->assertThat(((ApiException)failure).code()).isEqualTo(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE));
        assertThat(wall.commitAdvanced).isTrue();
        var after=service.list(reader,"READABLE",1,null);
        assertThat(after.items()).extracting(ProjectQueryService.Summary::projectId).containsExactly(first);
        assertThat(after.nextCursor()).isNull();
    }
    private static final class MutableClock extends Clock {
        final Instant origin=Instant.parse("2026-11-05T00:00:00Z");Instant current=origin;
        Instant advanceAtNextCommit;boolean commitAdvanced;
        @Override public Instant instant(){
            if(advanceAtNextCommit!=null&&TransactionSynchronizationManager.isActualTransactionActive()&&TransactionSynchronizationManager.isSynchronizationActive()){
                Instant deadline=advanceAtNextCommit;advanceAtNextCommit=null;
                // Register inside the real REQUIRES_NEW read transaction, before TimeAuthority's final barrier.
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                    @Override public int getOrder(){return Integer.MAX_VALUE-1;}
                    @Override public void beforeCommit(boolean readOnly){current=deadline;commitAdvanced=true;}
                });
            }
            return current;
        }
        @Override public ZoneId getZone(){return ZoneOffset.UTC;}
        @Override public Clock withZone(ZoneId zone){return this;}
    }
}
