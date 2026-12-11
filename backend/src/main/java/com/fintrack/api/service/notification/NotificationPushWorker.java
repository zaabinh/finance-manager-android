package com.fintrack.api.service.notification;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Profile("!test")
public class NotificationPushWorker {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final PushSender sender;
    private final Clock clock;
    private final MeterRegistry metrics;
    private final FinanceNotificationProducer producer;
    private static final Logger log=LoggerFactory.getLogger(NotificationPushWorker.class);
    public NotificationPushWorker(JdbcTemplate jdbc,PlatformTransactionManager manager,PushSender sender,Clock clock,MeterRegistry metrics,FinanceNotificationProducer producer) {
        this.jdbc=jdbc;this.tx=new TransactionTemplate(manager);this.sender=sender;this.clock=clock;this.metrics=metrics;this.producer=producer;
        // No PII/token labels: backlog size and age of the oldest undelivered row only.
        Gauge.builder("fintrack.notification.push.backlog",()->backlog("count(*)")).register(metrics);
        Gauge.builder("fintrack.notification.push.oldest.pending.seconds",this::oldestAge).register(metrics);
    }
    private double backlog(String expr) {
        try {return jdbc.queryForObject("SELECT "+expr+" FROM fintrack.notification_push_outbox WHERE state IN ('PENDING','RETRY','IN_FLIGHT')",Number.class).doubleValue();}
        catch(RuntimeException error) {return Double.NaN;}
    }
    private double oldestAge() {
        try {
            Timestamp oldest=jdbc.queryForObject("SELECT min(next_attempt_at) FROM fintrack.notification_push_outbox WHERE state IN ('PENDING','RETRY','IN_FLIGHT')",Timestamp.class);
            return oldest==null?0:Math.max(0,Duration.between(oldest.toInstant(),clock.instant()).toSeconds());
        } catch(RuntimeException error) {return Double.NaN;}
    }
    static final class Claim {
        UUID id,claim,user,notification,installation,binding;
        int attempts;
        Instant expires;
        @Override public String toString() { return "PushClaim[id="+id+"]"; }
    }
    public void drain(int batch) {
        if(TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Push cannot join a notification writer transaction");
        for(int i=0;i<batch;i++) {
            Claim c=claim();if(c==null)return;
            if(prepare(c)==null)continue;
            // Complete any OAuth network exchange before checking logout/account/preferences immediately before FCM.
            PushSender.Outcome prepared;
            try {prepared=sender.prepare();}catch(RuntimeException error){prepared=PushSender.Outcome.TRANSIENT;}
            if(prepared!=PushSender.Outcome.ACCEPTED) {complete(c,prepared);continue;}
            var ready=prepare(c);if(ready==null)continue;
            long remaining=Duration.between(clock.instant(),c.expires).toSeconds();
            if(remaining<1) {finish(c,"CANCELLED","EXPIRED",null);continue;}
            // Data-only, strictly the whitelisted contract keys; no user/financial data.
            var data=new HashMap<String,String>();data.put("version","1");data.put("notificationId",c.notification.toString());
            data.put("type",(String)ready.get("type"));data.put("accountBindingId",c.binding.toString());data.put("expiresAt",c.expires.toString());
            PushSender.Result result;
            try { result=sender.send((String)ready.get("token"),data,Math.min(3600,remaining)); }
            catch(RuntimeException error) { result=PushSender.Result.of(PushSender.Outcome.TRANSIENT); }
            if(result.outcome()==PushSender.Outcome.UNREGISTERED) {
                jdbc.update("UPDATE fintrack.notification_devices SET enabled=false WHERE installation_id=? AND user_id=? AND binding_id=? AND token=?",c.installation,c.user,c.binding,ready.get("token"));
            }
            complete(c,result.outcome(),result.retryAfter());
        }
    }
    private void complete(Claim c,PushSender.Outcome result) { complete(c,result,null); }
    private void complete(Claim c,PushSender.Outcome result,Duration retryAfter) {
        if(result==PushSender.Outcome.ACCEPTED) {finish(c,"SENT","ACCEPTED",null);return;}
        if(result==PushSender.Outcome.TRANSIENT) {
            Duration delay=retryAfter!=null?retryAfter.compareTo(Duration.ofSeconds(1))<0?Duration.ofSeconds(1):retryAfter.compareTo(Duration.ofHours(1))>0?Duration.ofHours(1):retryAfter
                    :backoff(c.attempts,ThreadLocalRandom.current().nextDouble());
            Instant next=clock.instant().plus(delay);
            if(c.attempts<5&&next.isBefore(c.expires)) finish(c,"RETRY","TRANSIENT",next);
            else finish(c,"DEAD","TRANSIENT_EXHAUSTED",null);
            return;
        }
        if(result==PushSender.Outcome.CONFIGURATION) log.warn("FCM push rejected for configuration/credentials; delivery marked DEAD");
        finish(c,"DEAD",result.name(),null);
    }
    /** 30s * 2^(attempt-1) with +/-20% jitter; unit in [0,1). */
    static Duration backoff(int attempts,double unit) {
        double base=30_000d*Math.pow(2,Math.max(0,attempts-1));
        return Duration.ofMillis((long)(base*(0.8+0.4*unit)));
    }
    Claim claim() {
        return tx.execute(status->{
            var rows=jdbc.queryForList("""
                SELECT * FROM fintrack.notification_push_outbox WHERE
                (state IN ('PENDING','RETRY') AND next_attempt_at<=?) OR (state='IN_FLIGHT' AND lease_until<=?)
                ORDER BY next_attempt_at,delivery_id FOR UPDATE SKIP LOCKED LIMIT 1
                """,Timestamp.from(clock.instant()),Timestamp.from(clock.instant()));
            if(rows.isEmpty())return null;
            var r=rows.getFirst();var c=new Claim();c.id=(UUID)r.get("delivery_id");c.user=(UUID)r.get("user_id");
            c.notification=(UUID)r.get("notification_id");c.installation=(UUID)r.get("installation_id");c.binding=(UUID)r.get("binding_id");
            c.claim=UUID.randomUUID();c.attempts=((Number)r.get("attempts")).intValue()+1;c.expires=((Timestamp)r.get("expires_at")).toInstant();
            jdbc.update("UPDATE fintrack.notification_push_outbox SET state='IN_FLIGHT',attempts=?,claim_token=?,lease_until=? WHERE delivery_id=?",c.attempts,c.claim,Timestamp.from(clock.instant().plusSeconds(90)),c.id);
            return c;
        });
    }
    Map<String,Object> prepare(Claim c) {
        var rows=jdbc.queryForList("""
            SELECT d.token,n.type,n.payload
            FROM fintrack.notification_push_outbox o
            JOIN fintrack.notifications n ON n.id=o.notification_id AND n.user_id=o.user_id
            JOIN fintrack.notification_devices d ON d.installation_id=o.installation_id
            JOIN fintrack.users u ON u.id=o.user_id
            JOIN fintrack.notification_settings p ON p.user_id=o.user_id
            WHERE o.delivery_id=? AND o.state='IN_FLIGHT' AND o.claim_token=? AND o.lease_until>?
              AND o.expires_at>? AND o.attempts<=5
              AND d.user_id=o.user_id AND d.binding_id=o.binding_id AND d.enabled AND d.updated_at>?
              AND u.status='ACTIVE' AND u.email_verified
              AND n.read_at IS NULL AND n.deleted_at IS NULL AND p.notifications_enabled
              AND CASE n.type WHEN 'BUDGET_WARNING' THEN p.budget_alert_enabled
                WHEN 'BUDGET_EXCEEDED' THEN p.budget_exceed_alert_enabled
                WHEN 'SYSTEM' THEN p.other_notifications_enabled ELSE false END
              AND EXISTS(SELECT 1 FROM fintrack.refresh_sessions s WHERE s.user_id=d.user_id AND s.family_id=d.family_id
                AND s.revoked_at IS NULL AND s.expires_at>?)
            """,c.id,c.claim,Timestamp.from(clock.instant()),Timestamp.from(clock.instant()),Timestamp.from(clock.instant().minus(Duration.ofDays(30))),Timestamp.from(clock.instant()));
        if(rows.isEmpty()) {finish(c,"CANCELLED","INELIGIBLE",null);return null;}
        var row=rows.getFirst();
        // SYSTEM has no budget payload; its eligibility is fully checked by the query above.
        if("SYSTEM".equals(row.get("type"))) return row;
        // Reuse the producer's freshness (preferences, cycle/context, superseded severity, archived/deleted budget or month).
        boolean fresh;
        try {fresh=producer.fresh(c.user,(String)row.get("type"),NotificationJson.read(row.get("payload").toString()));}
        catch(RuntimeException error) {fresh=false;}
        if(!fresh) {finish(c,"CANCELLED","STALE",null);return null;}
        return row;
    }
    void finish(Claim c,String state,String reason,Instant next) {
        int changed=jdbc.update("""
            UPDATE fintrack.notification_push_outbox SET state=?,reason=?,next_attempt_at=COALESCE(?,next_attempt_at),
            sent_at=CASE WHEN ?='SENT' THEN ? ELSE sent_at END,claim_token=NULL,lease_until=NULL
            WHERE delivery_id=? AND state='IN_FLIGHT' AND claim_token=? AND lease_until>?
            """,state,reason,next==null?null:Timestamp.from(next),state,Timestamp.from(clock.instant()),c.id,c.claim,Timestamp.from(clock.instant()));
        if(changed>0)metrics.counter("fintrack.notification.push","state",state,"reason",reason).increment();
    }
}
