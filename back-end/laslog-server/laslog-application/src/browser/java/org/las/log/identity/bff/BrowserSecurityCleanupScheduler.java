package org.las.log.identity.bff;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntSupplier;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** Physical-container cleanup has its own finite worker and cannot delay token revocation. */
public final class BrowserSecurityCleanupScheduler implements SmartLifecycle,DisposableBean {
    private final IntSupplier cleanup;
    private final Duration interval;
    private final AtomicBoolean tick=new AtomicBoolean();
    private final ThreadPoolTaskScheduler scheduler=new ThreadPoolTaskScheduler();
    private volatile boolean running;
    public BrowserSecurityCleanupScheduler(IntSupplier cleanup,Duration interval){this.cleanup=cleanup;this.interval=interval;}
    public int runBatch(){if(!tick.compareAndSet(false,true))return 0;try{return cleanup.getAsInt();}finally{tick.set(false);}}
    @Override public void start(){
        if(running)return;
        scheduler.setPoolSize(1);scheduler.setThreadNamePrefix("laslog-browser-security-cleanup-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);scheduler.initialize();running=true;
        scheduler.scheduleWithFixedDelay(()->{
            try{runBatch();}catch(RuntimeException failure){org.slf4j.LoggerFactory.getLogger(BrowserSecurityCleanupScheduler.class).warn("Browser security cleanup unavailable");}
        },Instant.now().plus(interval),interval);
    }
    @Override public void stop(){running=false;scheduler.shutdown();}
    @Override public boolean isRunning(){return running;}
    @Override public void destroy(){stop();}
}
