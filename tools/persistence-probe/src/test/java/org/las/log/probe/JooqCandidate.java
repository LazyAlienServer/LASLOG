package org.las.log.probe;

import static org.jooq.impl.DSL.*;
import static org.las.log.probe.generated.Tables.*;

import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.las.log.probe.ProbeModels.*;
import org.las.log.probe.generated.enums.Visibility;

public final class JooqCandidate implements Candidate {
    private final DSLContext sql;
    public JooqCandidate(DSLContext sql) { this.sql = sql; }
    @Override public String name() { return "jooq-oss"; }

    /** Explicit shared predicate. Commercial Policy injection is intentionally unavailable. */
    private Condition readable(ProjectQuery q) {
        var membership = exists(selectOne().from(PROJECT_MEMBERS)
                .where(PROJECT_MEMBERS.PROJECT_ID.eq(PROJECTS.ID))
                .and(PROJECT_MEMBERS.PRINCIPAL_ID.eq(PRINCIPALS.ID))
                .and(PROJECT_MEMBERS.ACTIVE.isTrue()));
        var grant = exists(selectOne().from(VISITOR_GRANTS)
                .where(VISITOR_GRANTS.PROJECT_ID.eq(PROJECTS.ID))
                .and(VISITOR_GRANTS.PRINCIPAL_ID.eq(PRINCIPALS.ID))
                .and(VISITOR_GRANTS.REVOKED.isFalse())
                .and(VISITOR_GRANTS.VALID_UNTIL.isNull()
                        .or(VISITOR_GRANTS.VALID_UNTIL.gt(q.now().atOffset(ZoneOffset.UTC)))));
        Condition result = PRINCIPALS.SUSPENDED.isFalse()
                .and(PROJECTS.LIFECYCLE.in("ACTIVE", "ARCHIVED"))
                .and(PROJECTS.EXPIRES_AT.isNull().or(PROJECTS.EXPIRES_AT.gt(q.now().atOffset(ZoneOffset.UTC))))
                .and(PRINCIPALS.PLATFORM_ADMIN.isTrue()
                        .or(PRINCIPALS.PLATFORM_MEMBER.isTrue().and(
                                PROJECTS.VISIBILITY.eq(Visibility.MEMBER_VISIBLE).or(membership)))
                        .or(PROJECTS.VISITOR_ADMISSION.isTrue().and(grant)));
        if (q.lifecycle() != null) result = result.and(PROJECTS.LIFECYCLE.eq(q.lifecycle()));
        if (q.contains() != null) result = result.and(position(PROJECTS.NAME, val(q.contains())).gt(0));
        return result;
    }

    @Override public List<ProjectView> projects(ProjectQuery q) {
        var query = sql.select(PROJECTS.ID, PROJECTS.NAME, PROJECTS.VISIBILITY, PROJECTS.LIFECYCLE,
                        PROJECTS.VERSION, PROJECTS.CHANGED_AT, PROJECTS.EXPIRES_AT, PROJECTS.METADATA)
                .from(PROJECTS).join(PRINCIPALS).on(PRINCIPALS.ID.eq(q.actor()))
                .where(readable(q)).orderBy(PROJECTS.CHANGED_AT.desc(), PROJECTS.ID.desc());
        var limited = q.after() == null ? query.limit(q.limit())
                : query.seek(q.after().changedAt().atOffset(ZoneOffset.UTC), q.after().id()).limit(q.limit());
        return limited.fetch(r -> new ProjectView(r.value1(), r.value2(),
                ProbeModels.Visibility.valueOf(r.value3().getLiteral()), r.value4(), r.value5(),
                r.value6().toInstant(), r.value7() == null ? null : r.value7().toInstant(), r.value8().data()));
    }

    @Override public long projectCount(ProjectQuery q) {
        return sql.select(count()).from(PROJECTS).join(PRINCIPALS).on(PRINCIPALS.ID.eq(q.actor()))
                .where(readable(q)).fetchSingle().value1().longValue();
    }

    @Override public List<ApplicationView> applications(UUID actor) {
        var scopedAdmin = exists(selectOne().from(SERVER_ADMINS)
                .where(SERVER_ADMINS.SERVER_ID.eq(APPLICATIONS.SERVER_ID))
                .and(SERVER_ADMINS.PRINCIPAL_ID.eq(PRINCIPALS.ID)).and(SERVER_ADMINS.ACTIVE.isTrue()));
        return sql.select(APPLICATIONS.ID, APPLICATIONS.SERVER_ID, APPLICATIONS.APPLICANT_ID,
                        APPLICATIONS.STATE, APPLICATIONS.STATEMENT, APPLICATIONS.REVIEW_NOTE)
                .from(APPLICATIONS).join(PRINCIPALS).on(PRINCIPALS.ID.eq(actor))
                .where(PRINCIPALS.SUSPENDED.isFalse())
                .and(APPLICATIONS.APPLICANT_ID.eq(actor).or(PRINCIPALS.PLATFORM_ADMIN.isTrue()).or(scopedAdmin))
                .orderBy(APPLICATIONS.ID).fetch(r -> new ApplicationView(r.value1(), r.value2(), r.value3(),
                        r.value4(), r.value5(), r.value6()));
    }

    @Override public Invitation lockInvitation(UUID id) {
        return sql.select(INVITATIONS.ID, INVITATIONS.CAPACITY, INVITATIONS.REDEEMED, INVITATIONS.EXPIRES_AT)
                .from(INVITATIONS).where(INVITATIONS.ID.eq(id)).forUpdate()
                .fetchSingle(r -> new Invitation(r.value1(), r.value2(), r.value3(), r.value4().toInstant()));
    }
    @Override public boolean redeemed(UUID invitation, UUID principal) {
        return sql.fetchExists(selectOne().from(REDEMPTIONS).where(REDEMPTIONS.INVITATION_ID.eq(invitation))
                .and(REDEMPTIONS.PRINCIPAL_ID.eq(principal)));
    }
    @Override public void consumePlace(UUID invitation, UUID principal) {
        sql.insertInto(REDEMPTIONS).columns(REDEMPTIONS.ID, REDEMPTIONS.INVITATION_ID, REDEMPTIONS.PRINCIPAL_ID)
                .values(UUID.randomUUID(), invitation, principal).execute();
        sql.update(INVITATIONS).set(INVITATIONS.REDEEMED, INVITATIONS.REDEEMED.plus(1))
                .where(INVITATIONS.ID.eq(invitation)).execute();
    }
    @Override public boolean claimIdentity(UUID minecraftUuid, UUID owner) {
        return sql.insertInto(IDENTITY_LINKS)
                .columns(IDENTITY_LINKS.ID, IDENTITY_LINKS.MODE, IDENTITY_LINKS.MINECRAFT_UUID, IDENTITY_LINKS.OWNER_ID)
                .values(UUID.randomUUID(), "OFFLINE", minecraftUuid, owner).onConflictDoNothing()
                .returningResult(IDENTITY_LINKS.ID).fetch().size() == 1;
    }
    @Override public int rename(UUID project, long expectedVersion, String name) {
        return sql.update(PROJECTS).set(PROJECTS.NAME, name).set(PROJECTS.VERSION, PROJECTS.VERSION.plus(1))
                .where(PROJECTS.ID.eq(project)).and(PROJECTS.VERSION.eq(expectedVersion)).execute();
    }
    @Override public void audit(UUID target) {
        sql.insertInto(AUDIT).columns(AUDIT.ID, AUDIT.OPERATION, AUDIT.TARGET_ID)
                .values(UUID.randomUUID(), "PROBE", target).execute();
    }
    @Override public void outbox(UUID target) {
        sql.insertInto(OUTBOX).columns(OUTBOX.ID, OUTBOX.OPERATION, OUTBOX.TARGET_ID)
                .values(UUID.randomUUID(), "PROBE", target).execute();
    }
    @Override public List<UUID> lockPending(int limit) {
        return sql.select(OUTBOX.ID).from(OUTBOX).where(OUTBOX.STATE.eq("PENDING"))
                .orderBy(OUTBOX.ID).limit(limit).forUpdate().skipLocked().fetch(OUTBOX.ID);
    }
    @Override public void markClaimed(UUID job) {
        sql.update(OUTBOX).set(OUTBOX.STATE, "CLAIMED").where(OUTBOX.ID.eq(job)).execute();
    }
}
