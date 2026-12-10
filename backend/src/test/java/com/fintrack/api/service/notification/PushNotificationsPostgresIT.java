package com.fintrack.api.service.notification;

import static org.assertj.core.api.Assertions.*;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.repository.*;
import com.fintrack.api.repository.admin.AdminNotificationRepository;
import com.fintrack.api.service.auth.TokenHash;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

class PushNotificationsPostgresIT {
    static PostgreSQLContainer<?> postgres;
    static JdbcTemplate jdbc;
    static JdbcTransactionManager manager;
    static TransactionTemplate tx;
    MutableClock clock;
    NotificationDeviceService devices;
    NotificationRepository notifications;
    UUID user,other,install,binding,family;
    String refresh;
    AtomicInteger sent;
    NotificationPushWorker worker;
    FinanceNotificationProducer producer;
    volatile boolean fresh;
    Map<String,String> delivered;
    @BeforeAll static void start() {
        postgres=new PostgreSQLContainer<>("postgres:17.7"); postgres.start();
        var ds=new DriverManagerDataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
        Flyway.configure().dataSource(ds).defaultSchema("fintrack").load().migrate();
        jdbc=new JdbcTemplate(ds);manager=new JdbcTransactionManager(ds);tx=new TransactionTemplate(manager);
    }
    @AfterAll static void stop() { if(postgres!=null)postgres.stop(); }
    @BeforeEach void setup() {
        jdbc.execute("TRUNCATE fintrack.users CASCADE");
        // Outbox defaults use the database clock; move the deterministic worker beyond newly inserted due times.
        clock=new MutableClock(Instant.now().plusSeconds(300));notifications=new NotificationRepository(jdbc);
        devices=new NotificationDeviceService(jdbc,new UserRepository(jdbc),new RefreshSessionRepository(jdbc),clock);
        user=user();other=user();install=UUID.randomUUID();binding=UUID.randomUUID();family=UUID.randomUUID();
        refresh=session(user,family);sent=new AtomicInteger();
        producer=org.mockito.Mockito.mock(FinanceNotificationProducer.class);fresh=true;org.mockito.Mockito.when(producer.fresh(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any())).thenAnswer(i->fresh);
        worker=worker((token,data,ttl)->{assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();sent.incrementAndGet();delivered=Map.copyOf(data);return PushSender.Result.of(PushSender.Outcome.ACCEPTED);});
    }
    @Test void adminAndFinanceInsertsMustHaveAtomicPushEnqueueTrigger() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_trigger WHERE tgname='notification_push_enqueue' AND NOT tgisinternal",Long.class)).isEqualTo(1);
    }
    @Test void budgetTypesEnqueueAndRollbackWithTheirInboxTransaction() {
        register();
        tx.execute(s->notifications.insert(user,"warning/1","BUDGET_WARNING","Private","45k",45000L,Map.of()));
        tx.execute(s->notifications.insert(user,"exceeded/1","BUDGET_EXCEEDED","Private","45k",45000L,Map.of()));
        tx.execute(s->notifications.insert(user,"daily/1","DAILY_REMINDER","a","b",null,Map.of()));
        assertThat(count()).isEqualTo(2);
        tx.executeWithoutResult(s->{notifications.insert(user,"rollback","BUDGET_WARNING","a","b",null,Map.of());s.setRollbackOnly();});
        assertThat(count()).isEqualTo(2);
        UUID duplicate=tx.execute(s->notifications.insert(user,"warning/1","BUDGET_WARNING","a","b",null,Map.of()));assertThat(duplicate).isNull();
        assertThat(count()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT min(expires_at)<=now()+interval '61 minutes' AND max(expires_at)>now()+interval '59 minutes' FROM fintrack.notification_push_outbox",Boolean.class)).isTrue();
        worker.drain(20);assertThat(sent).hasValue(2);assertThat(states()).containsOnly("SENT");
        assertThat(delivered.keySet()).containsExactlyInAnyOrder("version","notificationId","type","accountBindingId","expiresAt");
        assertThat(delivered).containsEntry("version","1").containsEntry("accountBindingId",binding.toString());
    }
    @Test void adminSystemPushReachesEveryEligibleDeviceWithoutSendingAdminContent() {
        register();
        UUID second=UUID.randomUUID(), secondBinding=UUID.randomUUID();
        tx.executeWithoutResult(s->devices.register(user,second,"FCM-SECOND",refresh,secondBinding));
        tx.executeWithoutResult(s->devices.register(other,UUID.randomUUID(),"FCM-OTHER",session(other,UUID.randomUUID()),UUID.randomUUID()));
        jdbc.update("UPDATE fintrack.notification_settings SET budget_alert_enabled=false,budget_exceed_alert_enabled=false WHERE user_id=?",user);
        UUID adminId=insertSystem();
        assertThat(count()).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT DISTINCT user_id FROM fintrack.notification_push_outbox",UUID.class)).containsExactly(user);
        worker.drain(20);worker.drain(20);
        assertThat(sent).hasValue(2);assertThat(states()).containsOnly("SENT");
        UUID inboxId=jdbc.queryForObject("SELECT id FROM fintrack.notifications WHERE admin_notification_id=?",UUID.class,adminId);
        assertThat(delivered).containsEntry("type","SYSTEM").containsEntry("notificationId",inboxId.toString());
        assertThat(delivered.keySet()).containsExactlyInAnyOrder("version","notificationId","type","accountBindingId","expiresAt");
        org.mockito.Mockito.verifyNoInteractions(producer);
    }
    @Test void adminSystemEnqueueRollsBackAndNeverReplaysHistory() {
        insertSystem();register();assertThat(count()).isZero();
        tx.executeWithoutResult(s->{insertSystem();assertThat(count()).isEqualTo(1);s.setRollbackOnly();});
        assertThat(count()).isZero();
        insertSystem();register();assertThat(count()).isEqualTo(1);
    }
    @Test void systemReadDeleteDisabledPreferencesAndLogoutCancelBeforeNetwork() {
        register();
        for(String change:List.of("UPDATE fintrack.notifications SET read_at=now()",
                "UPDATE fintrack.notifications SET deleted_at=now()",
                "UPDATE fintrack.notification_settings SET notifications_enabled=false",
                "UPDATE fintrack.notification_settings SET other_notifications_enabled=false",
                "UPDATE fintrack.users SET status='DISABLED' WHERE id='"+user+"'",
                "UPDATE fintrack.refresh_sessions SET revoked_at=now(),revoke_reason='LOGOUT' WHERE family_id='"+family+"'")) {
            insertSystem();jdbc.update(change);worker.drain(20);assertThat(sent).hasValue(0);
            jdbc.update("UPDATE fintrack.notification_settings SET notifications_enabled=true,other_notifications_enabled=true");
            jdbc.update("UPDATE fintrack.users SET status='ACTIVE'");
        }
        assertThat(count()).isEqualTo(6);assertThat(states()).containsOnly("CANCELLED");
        org.mockito.Mockito.verifyNoInteractions(producer);
    }
    @Test void systemPushIsCancelledWhenDeviceChangesAccountDuringOAuth() {
        register();insertSystem();
        worker=worker(new PushSender() {
            public Outcome prepare() {
                String otherRefresh=session(other,UUID.randomUUID());
                tx.executeWithoutResult(s->devices.register(other,install,"FCM-NEW",otherRefresh,UUID.randomUUID()));
                return Outcome.ACCEPTED;
            }
            public Result send(String token,Map<String,String> data,long ttl) {sent.incrementAndGet();return Result.of(Outcome.ACCEPTED);}
        });
        worker.drain(20);assertThat(sent).hasValue(0);assertThat(states()).containsOnly("CANCELLED");
    }
    @Test void devicesOfAnotherOwnerNeverReceiveThisUsersNotification() {
        register();UUID otherInstall=UUID.randomUUID();
        tx.executeWithoutResult(s->devices.register(other,otherInstall,"FCM-OTHER",session(other,UUID.randomUUID()),UUID.randomUUID()));
        insert();assertThat(jdbc.queryForObject("SELECT count(*) FROM fintrack.notification_push_outbox WHERE installation_id=?",Long.class,otherInstall)).isZero();
        assertThat(count()).isEqualTo(1);
    }
    @Test void staleOrSupersededBudgetAlertIsCancelledAndFreshnessErrorsToo() {
        register();insert();fresh=false;worker.drain(20);assertThat(sent).hasValue(0);
        assertThat(jdbc.queryForObject("SELECT reason FROM fintrack.notification_push_outbox",String.class)).isEqualTo("STALE");
        jdbc.update("DELETE FROM fintrack.notification_push_outbox");fresh=true;insert();
        org.mockito.Mockito.when(producer.fresh(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any())).thenThrow(new IllegalStateException("deleted budget"));
        worker.drain(20);assertThat(sent).hasValue(0);assertThat(jdbc.queryForObject("SELECT reason FROM fintrack.notification_push_outbox",String.class)).isEqualTo("STALE");
    }
    @Test void transientFailureHonorsRetryAfterAndNeverRetriesPastExpiry() {
        register();insert();worker=worker((t,d,ttl)->new PushSender.Result(PushSender.Outcome.TRANSIENT,Duration.ofSeconds(120)));
        worker.drain(20);assertThat(states()).containsOnly("RETRY");
        long delay=jdbc.queryForObject("SELECT extract(epoch FROM next_attempt_at)::bigint FROM fintrack.notification_push_outbox",Long.class)-clock.instant().getEpochSecond();
        assertThat(delay).isBetween(119L,121L);
        jdbc.update("DELETE FROM fintrack.notification_push_outbox");insert();
        worker=worker((t,d,ttl)->new PushSender.Result(PushSender.Outcome.TRANSIENT,Duration.ofHours(1)));
        clock.advance(Duration.ofMinutes(1));worker.drain(20);assertThat(states()).containsOnly("DEAD");
    }
    @Test void backoffIsExponentialWithBoundedJitter() {
        assertThat(NotificationPushWorker.backoff(1,0)).isEqualTo(Duration.ofSeconds(24));
        assertThat(NotificationPushWorker.backoff(3,0.5)).isEqualTo(Duration.ofSeconds(120));
        assertThat(NotificationPushWorker.backoff(2,0.999)).isLessThan(Duration.ofSeconds(72));
    }
    @Test void configurationAndPermanentErrorsAreDeadWithoutRetryOrRevocation() {
        register();insert();worker=worker((t,d,ttl)->PushSender.Result.of(PushSender.Outcome.CONFIGURATION));worker.drain(20);
        assertThat(states()).containsOnly("DEAD");assertThat(enabled()).isTrue();
        jdbc.update("DELETE FROM fintrack.notification_push_outbox");insert();worker=worker((t,d,ttl)->PushSender.Result.of(PushSender.Outcome.PERMANENT));worker.drain(20);
        assertThat(states()).containsOnly("DEAD");assertThat(enabled()).isTrue();
    }
    @Test void staleRefreshTokenGets409NotAnAuthenticationFailure() {
        var error=catchThrowableOfType(AppException.class,()->tx.executeWithoutResult(s->devices.register(user,install,"FCM","stale-refresh-token",binding)));
        assertThat(error.getStatus().value()).isEqualTo(409);
        var other401=catchThrowableOfType(AppException.class,()->tx.executeWithoutResult(s->devices.register(other,install,"FCM",refresh,binding)));
        assertThat(other401.getStatus().value()).isEqualTo(409);
    }
    @Test void backlogGaugesReportPendingRows() {
        var registry=new SimpleMeterRegistry();new NotificationPushWorker(jdbc,manager,(t,d,ttl)->PushSender.Result.of(PushSender.Outcome.ACCEPTED),clock,registry,producer);
        register();insert();assertThat(registry.get("fintrack.notification.push.backlog").gauge().value()).isEqualTo(1.0);
        assertThat(registry.get("fintrack.notification.push.oldest.pending.seconds").gauge().value()).isGreaterThanOrEqualTo(0);
    }
    @Test void registrationDoesNotReplayHistoryOrDuplicatePerDevice() {
        insert();register();assertThat(count()).isZero();insert();
        register();assertThat(count()).isEqualTo(1);
        worker.drain(20);worker.drain(20);assertThat(sent).hasValue(1);
    }
    @Test void registrationRequiresLiveMatchingUserSessionAndNeverPrintsSecrets() {
        assertThatThrownBy(()->tx.executeWithoutResult(s->devices.register(other,install,"FCM",refresh,binding))).isInstanceOf(AppException.class);
        register();jdbc.update("UPDATE fintrack.refresh_sessions SET revoked_at=now(),revoke_reason='LOGOUT' WHERE family_id=?",family);
        assertThatThrownBy(this::register).isInstanceOf(AppException.class);
        assertThat(new com.fintrack.api.controller.NotificationDeviceController.Registration("private token","private refresh",binding).toString()).doesNotContain("private");
    }
    @Test void revokeFencesOwnerAndBindingAndIsIdempotent() {
        register();tx.executeWithoutResult(s->devices.revoke(other,install,binding));
        tx.executeWithoutResult(s->devices.revoke(user,install,UUID.randomUUID()));assertThat(enabled()).isTrue();
        tx.executeWithoutResult(s->devices.revoke(user,install,binding));tx.executeWithoutResult(s->devices.revoke(user,install,binding));assertThat(enabled()).isFalse();
        insert();assertThat(count()).isZero();
    }
    @Test void newerLoginReplacesAccountButDelayedOldRegistrationCannotStealItBack() {
        register();String newRefresh=session(other,UUID.randomUUID());UUID newBinding=UUID.randomUUID();
        tx.executeWithoutResult(s->devices.register(other,install,"FCM-NEW",newRefresh,newBinding));
        assertThatThrownBy(this::register).isInstanceOf(AppException.class);
        tx.executeWithoutResult(s->devices.revoke(user,install,binding));assertThat(enabled()).isTrue();
        assertThat(jdbc.queryForObject("SELECT user_id FROM fintrack.notification_devices WHERE installation_id=?",UUID.class,install)).isEqualTo(other);
    }
    @Test void delayedRegistrationCannotResurrectAnExplicitlyRevokedBinding() {
        register();tx.executeWithoutResult(s->devices.revoke(user,install,binding));assertThatThrownBy(this::register).isInstanceOf(AppException.class);
        family=UUID.randomUUID();refresh=session(user,family);binding=UUID.randomUUID();register();assertThat(enabled()).isTrue();
    }
    @Test void tokenTransferIsUniqueAndOldOutboxCannotSendToNewBinding() {
        register();insert();UUID second=UUID.randomUUID();String r=session(other,UUID.randomUUID());
        tx.executeWithoutResult(s->devices.register(other,second,"FCM",r,UUID.randomUUID()));
        assertThat(enabled()).isFalse();worker.drain(20);assertThat(sent).hasValue(0);assertThat(states()).containsOnly("CANCELLED");
    }
    @Test void capAndExpiryBoundActiveRegistrations() {
        for(int i=0;i<20;i++) {final int n=i;tx.executeWithoutResult(s->devices.register(user,UUID.randomUUID(),"token"+n,refresh,UUID.randomUUID()));}
        assertThatThrownBy(this::register).isInstanceOf(AppException.class);
        jdbc.update("UPDATE fintrack.notification_devices SET updated_at=now()-interval '31 days'");
        register();assertThat(jdbc.queryForObject("SELECT count(*) FROM fintrack.notification_devices WHERE enabled",Long.class)).isEqualTo(1);
    }
    @Test void maximumLengthTokensNeverOverflowThePostgresUniqueIndex() {
        String maximum="\u03b1".repeat(4096);
        tx.executeWithoutResult(s->devices.register(user,install,maximum,refresh,binding));
        assertThat(jdbc.queryForObject("SELECT length(token) FROM fintrack.notification_devices",Integer.class)).isEqualTo(4096);
        assertThat(jdbc.queryForObject("SELECT length(token_hash) FROM fintrack.notification_devices",Integer.class)).isEqualTo(64);
    }
    @Test void loggedOutInstallationsNeverConsumeActiveDeviceQuota() {
        for(int i=0;i<20;i++){final int n=i;tx.executeWithoutResult(s->devices.register(user,UUID.randomUUID(),"old"+n,refresh,UUID.randomUUID()));}
        jdbc.update("UPDATE fintrack.refresh_sessions SET revoked_at=now(),revoke_reason='LOGOUT' WHERE family_id=?",family);
        family=UUID.randomUUID();refresh=session(user,family);binding=UUID.randomUUID();register();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fintrack.notification_devices WHERE enabled",Long.class)).isEqualTo(1);
    }
    @Test void logoutAndPasswordResetAndReuseRevocationsCancelPendingDelivery() {
        for(String reason:List.of("LOGOUT","PASSWORD_RESET","REUSE_DETECTED")) {
            register();insert();jdbc.update("UPDATE fintrack.refresh_sessions SET revoked_at=now(),revoke_reason=? WHERE family_id=?",reason,family);
            worker.drain(20);assertThat(sent).hasValue(0);
            family=UUID.randomUUID();refresh=session(user,family);binding=UUID.randomUUID();
        }
        assertThat(states()).containsOnly("CANCELLED");
    }
    @Test void refreshRotationKeepsFamilyDeliveryEligible() {
        register();insert();jdbc.update("UPDATE fintrack.refresh_sessions SET revoked_at=now(),revoke_reason='ROTATED' WHERE family_id=?",family);
        session(user,family);worker.drain(20);assertThat(sent).hasValue(1);
    }
    @Test void readDeleteInactiveAndEveryPreferenceGateCancelBeforeNetwork() {
        register();
        for(String change:List.of("UPDATE fintrack.notifications SET read_at=now()","UPDATE fintrack.notifications SET deleted_at=now()",
                "UPDATE fintrack.users SET status='DISABLED' WHERE id='"+user+"'",
                "UPDATE fintrack.notification_settings SET notifications_enabled=false","UPDATE fintrack.notification_settings SET budget_alert_enabled=false")) {
            insert();jdbc.update(change);worker.drain(20);assertThat(sent).hasValue(0);
            jdbc.update("UPDATE fintrack.users SET status='ACTIVE'");jdbc.update("UPDATE fintrack.notification_settings SET notifications_enabled=true,budget_alert_enabled=true");
        }
        tx.executeWithoutResult(s->notifications.insert(user,UUID.randomUUID().toString(),"BUDGET_EXCEEDED","a","b",null,Map.of()));
        jdbc.update("UPDATE fintrack.notification_settings SET budget_exceed_alert_enabled=false");worker.drain(20);assertThat(sent).hasValue(0);
        assertThat(states()).containsOnly("CANCELLED");
    }
    @Test void expiredDeviceAndExpiredDeliveryAreCancelled() {
        register();insert();jdbc.update("UPDATE fintrack.notification_devices SET updated_at=now()-interval '31 days'");worker.drain(20);
        register();insert();clock.advance(Duration.ofHours(2));worker.drain(20);
        assertThat(sent).hasValue(0);assertThat(states()).containsOnly("CANCELLED");
    }
    @Test void retryBackoffAndAttemptsAreBounded() {
        register();insert();var calls=new AtomicInteger();worker=worker((token,data,ttl)->{calls.incrementAndGet();return PushSender.Result.of(PushSender.Outcome.TRANSIENT);});
        for(int i=0;i<5;i++) {worker.drain(20);worker.drain(20);assertThat(calls).hasValue(i+1);clock.advance(Duration.ofMinutes(10));}
        worker.drain(20);assertThat(calls.get()).isLessThanOrEqualTo(5);assertThat(states()).containsOnly("DEAD");
    }
    @Test void expiredLeaseIsReclaimedAndStaleClaimCannotFinish() {
        register();insert();var a=worker.claim();assertThat(worker.claim()).isNull();clock.advance(Duration.ofSeconds(91));var b=worker.claim();
        worker.finish(a,"SENT","ACCEPTED",null);assertThat(states()).containsOnly("IN_FLIGHT");
        assertThat(b.claim).isNotEqualTo(a.claim);worker.finish(b,"SENT","ACCEPTED",null);assertThat(states()).containsOnly("SENT");
    }
    @Test void concurrentClaimsUseSkipLockedAndNeverShareOneDelivery() throws Exception {
        register();insert();var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var a=pool.submit(()->{gate.await();return worker.claim();});var b=pool.submit(()->{gate.await();return worker.claim();});gate.countDown();
            assertThat(Arrays.asList(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS))).filteredOn(Objects::nonNull).hasSize(1);
        }
    }
    @Test void unregisteredTokenDisablesOnlyTheTokenThatFailed() {
        register();insert();worker=worker((token,data,ttl)->{tx.executeWithoutResult(s->devices.register(user,install,"rotated-token",refresh,binding));return PushSender.Result.of(PushSender.Outcome.UNREGISTERED);});
        worker.drain(20);assertThat(enabled()).isTrue();assertThat(states()).containsOnly("DEAD");
    }
    @Test void workerRejectsAmbientWriterTransaction() {
        assertThatThrownBy(()->tx.executeWithoutResult(s->worker.drain(1))).isInstanceOf(IllegalStateException.class);
    }
    @Test void logoutDuringOAuthIsRecheckedBeforeFcmHttp() {
        register();insert();worker=worker(new PushSender() {
            public Outcome prepare(){jdbc.update("UPDATE fintrack.refresh_sessions SET revoked_at=now(),revoke_reason='LOGOUT' WHERE family_id=?",family);return Outcome.ACCEPTED;}
            public Result send(String token,Map<String,String> data,long ttl){sent.incrementAndGet();return Result.of(Outcome.ACCEPTED);}
        });
        worker.drain(20);assertThat(sent).hasValue(0);assertThat(states()).containsOnly("CANCELLED");
    }
    UUID insertSystem() {
        return tx.execute(s->{
            var admin=new AdminNotificationRepository(new NamedParameterJdbcTemplate(jdbc),notifications);
            var notice=admin.createNotification(other,"Private admin","Secret body","SPECIFIC",1,UUID.randomUUID(),"0".repeat(64));
            admin.insertRecipients(notice,List.of(user));
            return notice.id();
        });
    }
    UUID user() {
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO fintrack.users(id,username,email,password_hash,email_verified) VALUES(?,?,?,'hash',true)",id,"u"+id,"u"+id+"@example.test");
        jdbc.update("INSERT INTO fintrack.notification_settings(user_id,notifications_enabled,daily_reminder_enabled) VALUES(?,true,true)",id);return id;
    }
    String session(UUID owner,UUID familyId) {
        String raw=UUID.randomUUID().toString();jdbc.update("INSERT INTO fintrack.refresh_sessions(user_id,family_id,token_hash,expires_at) VALUES(?,?,?,?)",owner,familyId,TokenHash.sha256(raw),Timestamp.from(clock.instant().plus(Duration.ofDays(30))));return raw;
    }
    void register() { tx.executeWithoutResult(s->devices.register(user,install,"FCM",refresh,binding)); }
    UUID insert() { return tx.execute(s->notifications.insert(user,UUID.randomUUID().toString(),"BUDGET_WARNING","private","private",null,Map.of())); }
    long count() { return jdbc.queryForObject("SELECT count(*) FROM fintrack.notification_push_outbox",Long.class); }
    boolean enabled() { return jdbc.queryForObject("SELECT enabled FROM fintrack.notification_devices WHERE installation_id=?",Boolean.class,install); }
    List<String> states() { return jdbc.queryForList("SELECT state FROM fintrack.notification_push_outbox",String.class); }
    NotificationPushWorker worker(PushSender sender) { return new NotificationPushWorker(jdbc,manager,sender,clock,new SimpleMeterRegistry(),producer); }
    static class MutableClock extends Clock {
        Instant now;MutableClock(Instant now){this.now=now;}void advance(Duration value){now=now.plus(value);}
        public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}public Instant instant(){return now;}
    }
}
