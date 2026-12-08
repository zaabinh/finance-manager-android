package com.fintrack.api.service.notification;

import com.fintrack.api.entity.enums.UserStatus;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import com.fintrack.api.repository.RefreshSessionRepository;
import com.fintrack.api.repository.UserRepository;
import com.fintrack.api.service.auth.TokenHash;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!test")
public class NotificationDeviceService {
    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final RefreshSessionRepository sessions;
    private final Clock clock;
    public NotificationDeviceService(JdbcTemplate jdbc,UserRepository users,RefreshSessionRepository sessions,Clock clock) {
        this.jdbc=jdbc;this.users=users;this.sessions=sessions;this.clock=clock;
    }
    @Transactional
    public void register(UUID user,UUID installation,String token,String refresh,UUID binding) {
        var account=users.lockByIdForAuthentication(user).orElseThrow(NotificationDeviceService::invalid);
        if(account.status()!=UserStatus.ACTIVE||!account.emailVerified())throw invalid();
        var session=sessions.find(TokenHash.sha256(refresh),true).orElseThrow(NotificationDeviceService::invalid);
        if(!session.userId().equals(user)||!session.activeAt(clock.instant()))throw invalid();
        // Registration is rare; one transaction lock also serializes cross-account token/install transfers.
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(714380901)",Object.class);
        jdbc.update("""
            UPDATE fintrack.notification_devices d SET enabled=false WHERE d.user_id=? AND d.enabled AND
            (d.updated_at<=? OR NOT EXISTS(SELECT 1 FROM fintrack.refresh_sessions s WHERE s.user_id=d.user_id
              AND s.family_id=d.family_id AND s.revoked_at IS NULL AND s.expires_at>?))
            """,user,Timestamp.from(clock.instant().minus(java.time.Duration.ofDays(30))),Timestamp.from(clock.instant()));
        Instant started=jdbc.queryForObject("SELECT min(issued_at) FROM fintrack.refresh_sessions WHERE family_id=?",Timestamp.class,session.familyId()).toInstant();
        var old=jdbc.queryForList("SELECT family_id,family_started_at,binding_id,revoked_at FROM fintrack.notification_devices WHERE installation_id=? FOR UPDATE",installation);
        if(!old.isEmpty()) {
            var current=old.getFirst();
            boolean same=session.familyId().equals(current.get("family_id"));
            if((same&&(current.get("revoked_at")!=null||!binding.equals(current.get("binding_id"))))||(!same&&!started.isAfter(((Timestamp)current.get("family_started_at")).toInstant())))
                throw new AppException(HttpStatus.CONFLICT,ErrorCode.BAD_REQUEST,"Device binding has been replaced");
        }
        long active=jdbc.queryForObject("SELECT count(*) FROM fintrack.notification_devices WHERE user_id=? AND enabled AND installation_id<>?",Long.class,user,installation);
        if(active>=20)throw new AppException(HttpStatus.CONFLICT,ErrorCode.BAD_REQUEST,"Device registration limit reached");
        String tokenHash=TokenHash.sha256(token);
        var tokenOwner=jdbc.queryForList("SELECT family_id,family_started_at FROM fintrack.notification_devices WHERE token_hash=? AND enabled AND installation_id<>? FOR UPDATE",tokenHash,installation);
        if(!tokenOwner.isEmpty()&&!session.familyId().equals(tokenOwner.getFirst().get("family_id"))
                &&!started.isAfter(((Timestamp)tokenOwner.getFirst().get("family_started_at")).toInstant()))
            throw new AppException(HttpStatus.CONFLICT,ErrorCode.BAD_REQUEST,"Device binding has been replaced");
        jdbc.update("UPDATE fintrack.notification_devices SET enabled=false,updated_at=? WHERE token_hash=? AND installation_id<>? AND enabled",Timestamp.from(clock.instant()),tokenHash,installation);
        jdbc.update("""
            INSERT INTO fintrack.notification_devices(installation_id,user_id,family_id,family_started_at,binding_id,token,token_hash,updated_at)
            VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(installation_id) DO UPDATE SET user_id=EXCLUDED.user_id,
            family_id=EXCLUDED.family_id,family_started_at=EXCLUDED.family_started_at,binding_id=EXCLUDED.binding_id,
            token=EXCLUDED.token,token_hash=EXCLUDED.token_hash,enabled=true,revoked_at=NULL,updated_at=EXCLUDED.updated_at
            """,installation,user,session.familyId(),Timestamp.from(started),binding,token,tokenHash,Timestamp.from(clock.instant()));
    }
    @Transactional
    public void revoke(UUID user,UUID installation,UUID binding) {
        users.lockByIdForAuthentication(user);
        jdbc.update("UPDATE fintrack.notification_devices SET enabled=false,revoked_at=COALESCE(revoked_at,?),updated_at=? WHERE installation_id=? AND user_id=? AND binding_id=?",Timestamp.from(clock.instant()),Timestamp.from(clock.instant()),installation,user,binding);
    }
    private static AppException invalid() { return // 401 would make the Android authenticator refresh, retry the same stale body and then log the user out.
        new AppException(HttpStatus.CONFLICT,ErrorCode.BAD_REQUEST,"Device registration could not be accepted"); }
}
