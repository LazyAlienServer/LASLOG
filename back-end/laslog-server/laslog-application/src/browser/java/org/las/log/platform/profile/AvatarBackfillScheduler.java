package org.las.log.platform.profile;

import java.time.Duration;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

final class AvatarBackfillScheduler implements SmartLifecycle, DisposableBean {
    private final AvatarBackfill backfill;
    private final ThreadPoolTaskScheduler scheduler=new ThreadPoolTaskScheduler();
    private volatile boolean running;

    AvatarBackfillScheduler(AvatarBackfill backfill) { this.backfill=backfill; }
    @Override public void start() {
        if(running)return;
        scheduler.setPoolSize(1);scheduler.setThreadNamePrefix("laslog-avatar-backfill-");scheduler.initialize();
        running=true;
        scheduler.scheduleWithFixedDelay(()->{
            try { backfill.runBatch(); }
            catch(RuntimeException unavailable) {
                LoggerFactory.getLogger(AvatarBackfillScheduler.class).warn("Avatar cutover batch unavailable; new avatar reads remain closed");
            }
        },Duration.ofSeconds(5));
    }
    @Override public void stop() { running=false;scheduler.shutdown(); }
    @Override public boolean isRunning() { return running; }
    @Override public void destroy() { stop(); }
}
