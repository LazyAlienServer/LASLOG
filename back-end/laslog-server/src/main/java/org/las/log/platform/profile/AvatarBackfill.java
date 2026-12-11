package org.las.log.platform.profile;

import java.util.UUID;
import org.las.log.api.ApiException;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.profile.infrastructure.ProfileMapper;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Run cutover only after legacy writers are stopped and restore suppression has been replayed. */
final class AvatarBackfill {
    private static final int BATCH=16;
    private static final String NOT_NULL="SELECT attnotnull FROM pg_attribute WHERE attrelid='laslog.profile_avatars'::regclass AND attname='thumb_png' AND NOT attisdropped";
    private static final String CHECK_STATE="SELECT convalidated FROM pg_constraint WHERE conrelid='laslog.profile_avatars'::regclass AND conname='profile_avatar_thumbnail_present'";
    private static final long SCHEMA_LOCK=0x4c41534156415441L;
    private enum Stage { START, BACKFILL, VERIFY, TIGHTEN }
    private final AvatarBudget budget;
    private final ProfileMapper avatars;
    private final EntryMapper entry;
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final boolean reverify;
    private Stage stage=Stage.START;
    private UUID after;
    private boolean revisit;

    AvatarBackfill(AvatarBudget budget,ProfileMapper avatars,EntryMapper entry,JdbcClient jdbc,
            PlatformTransactionManager transactions,boolean reverify) {
        this.budget=budget;this.avatars=avatars;this.entry=entry;this.jdbc=jdbc;this.reverify=reverify;
        tx=new TransactionTemplate(transactions);tx.setTimeout(5);
    }

    synchronized void runBatch() {
        if(budget.isOpen())return;
        try(var lease=budget.acquireBackfill()) {
            if(stage==Stage.START) {
                var finalized=lease.database(()->Boolean.TRUE.equals(tx.execute(status->isFinalized())));
                if(finalized&&!reverify) { budget.openReads();return; }
                stage=finalized?Stage.VERIFY:Stage.BACKFILL;
            }
            if(stage!=Stage.TIGHTEN)scan(lease);
            if(stage==Stage.TIGHTEN) {
                try {
                    if(lease.database(()->Boolean.TRUE.equals(tx.execute(status->tighten()))))budget.openReads();
                } catch(DataIntegrityViolationException missing) {
                    stage=Stage.BACKFILL;
                    LoggerFactory.getLogger(AvatarBackfill.class).warn("Avatar cutover blocked by missing thumbnail");
                }
            }
        }
    }

    private void scan(AvatarBudget.Lease lease) {
        boolean missingOnly=stage==Stage.BACKFILL;
        var ids=lease.database(()->tx.execute(status->avatars.avatarIds(after,BATCH,missingOnly)));
        for(UUID id:ids) {
            var source=lease.database(()->tx.execute(status->avatars.avatarSource(id,missingOnly)));
            if(source!=null) {
                try {
                    if(missingOnly)revisit|=!fill(lease,id,source);
                    else if(source.thumbPng()==null) {
                        stage=Stage.BACKFILL;after=null;revisit=false;return;
                    } else ProfileAvatar.validateStored(source.png(),source.thumbPng());
                } catch(ApiException bad) {
                    if(bad.code()!=org.las.log.api.ApiErrorCode.IMAGE_NOT_DISPLAYABLE)throw bad;
                    LoggerFactory.getLogger(AvatarBackfill.class).warn("Avatar cutover blocked by invalid stored image");
                    revisit=true;
                }
            }
            after=id;
        }
        if(ids.size()==BATCH)return;
        if(!revisit)stage=missingOnly?Stage.VERIFY:Stage.TIGHTEN;
        after=null;revisit=false;
    }

    private boolean fill(AvatarBudget.Lease lease,UUID id,ProfileMapper.AvatarSource source) {
        byte[] thumbnail=ProfileAvatar.validateStored(source.png(),null);
        return lease.database(()->Boolean.TRUE.equals(tx.execute(status->{
            limits();
            if(!entry.shareGate())throw new IllegalStateException("platform gate unavailable");
            return avatars.lockAvatarProfile(id)!=null && avatars.backfillAvatarThumbnail(id,source.revision(),thumbnail)==1;
        })));
    }

    private boolean isFinalized() { return jdbc.sql(NOT_NULL).query(Boolean.class).single(); }

    /** Separate commits let validation use a lighter lock; SET NOT NULL reuses the validated proof. */
    private boolean tighten() {
        limits();
        if(!jdbc.sql("SELECT pg_try_advisory_xact_lock(:key)").param("key",SCHEMA_LOCK).query(Boolean.class).single())return false;
        if(isFinalized())return true;
        var check=jdbc.sql(CHECK_STATE).query(Boolean.class).optional();
        String sql;
        if(check.isEmpty())sql="ADD CONSTRAINT profile_avatar_thumbnail_present CHECK (thumb_png IS NOT NULL) NOT VALID";
        else if(!check.get())sql="VALIDATE CONSTRAINT profile_avatar_thumbnail_present";
        else sql="ALTER COLUMN thumb_png SET NOT NULL";
        jdbc.sql("ALTER TABLE laslog.profile_avatars "+sql).update();
        return check.orElse(false);
    }

    private void limits() {
        jdbc.sql("SET LOCAL lock_timeout='500ms'").update();
        jdbc.sql("SET LOCAL statement_timeout='4s'").update();
    }
}
