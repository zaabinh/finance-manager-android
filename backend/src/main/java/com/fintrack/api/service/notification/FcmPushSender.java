package com.fintrack.api.service.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!test")
public class FcmPushSender implements PushSender {
    private final HttpClient http;
    private final ObjectMapper json;
    private final URI endpoint;
    private final Credentials credentials;
    private final boolean enabled;
    @FunctionalInterface interface Credentials { String token() throws IOException; }
    @Autowired public FcmPushSender(ObjectMapper json,@Value("${app.notifications.push-enabled:false}") boolean enabled,
            @Value("${app.notifications.fcm-project-id:}") String project) {
        this.json=json;this.enabled=enabled;this.http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        if(!enabled) {endpoint=null;credentials=null;return;}
        if(!project.matches("[a-z][a-z0-9-]{4,61}[a-z0-9]"))throw new IllegalStateException("Invalid notification FCM project configuration");
        endpoint=URI.create("https://fcm.googleapis.com/v1/projects/"+project+"/messages:send");
        try {
            // ADC reads the externally mounted GOOGLE_APPLICATION_CREDENTIALS file; never ship a key in the image.
            String credentialPath=System.getenv("GOOGLE_APPLICATION_CREDENTIALS");
            if(credentialPath==null||credentialPath.isBlank())throw new IOException("Service account file required");
            GoogleCredentials google=GoogleCredentials.getApplicationDefault();
            if(!(google instanceof ServiceAccountCredentials))throw new IOException("Service account required");
            // Google's pinned HTTP transport bounds connect/read at 20s each; disable its internal retries.
            // One OAuth attempt plus the 15s FCM request stays below the worker's 90s lease.
            google=google.createScoped(List.of("https://www.googleapis.com/auth/firebase.messaging"))
                    .createWithCustomRetryStrategy(false);
            GoogleCredentials scoped=google;
            credentials=()->{scoped.refreshIfExpired();return scoped.getAccessToken().getTokenValue();};
        } catch(IOException error) { throw new IllegalStateException("Cannot load notification FCM service account"); }
    }
    FcmPushSender(ObjectMapper json,HttpClient http,URI endpoint,Credentials credentials) {
        this.json=json;this.http=http;this.endpoint=endpoint;this.credentials=credentials;enabled=true;
    }
    @Override public Outcome prepare() {
        if(!enabled)return Outcome.CONFIGURATION;
        try {credentials.token();return Outcome.ACCEPTED;}
        catch(IOException error) {return Outcome.TRANSIENT;}
        catch(RuntimeException error) {return Outcome.CONFIGURATION;}
    }
    @Override public Result send(String token,Map<String,String> data,long ttlSeconds) {
        if(!enabled)return Result.of(Outcome.CONFIGURATION);
        try {
            var request=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(15))
                    .header("Authorization","Bearer "+credentials.token()).header("Content-Type","application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload(token,data,ttlSeconds)))).build();
            var response=http.send(request,HttpResponse.BodyHandlers.ofString());
            Outcome outcome=classify(response.statusCode(),response.body(),json);
            return new Result(outcome,outcome==Outcome.TRANSIENT?parseRetryAfter(response.headers().firstValue("Retry-After").orElse(null),Instant.now()):null);
        } catch(InterruptedException error) {Thread.currentThread().interrupt();return Result.of(Outcome.TRANSIENT);}
        catch(IOException error) {return Result.of(Outcome.TRANSIENT);}
        catch(RuntimeException error) {return Result.of(Outcome.CONFIGURATION);}
    }
    /** Retry-After is delta-seconds or an HTTP-date; anything else is ignored. */
    static Duration parseRetryAfter(String value,Instant now) {
        if(value==null||value.isBlank())return null;
        String v=value.trim();
        try {
            if(v.matches("[0-9]{1,9}"))return Duration.ofSeconds(Long.parseLong(v));
            Duration d=Duration.between(now,java.time.ZonedDateTime.parse(v,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant());
            return d.isNegative()?Duration.ZERO:d;
        } catch(java.time.DateTimeException error) { return null; }
    }
    static final java.util.Set<String> KEYS=java.util.Set.of("version","notificationId","type","accountBindingId","expiresAt");
    static Map<String,Object> payload(String token,Map<String,String> data,long ttlSeconds) {
        if(!data.keySet().equals(KEYS))throw new IllegalArgumentException("Unsupported push metadata");
        return Map.of("message",Map.of("token",token,"data",Map.copyOf(data),"android",Map.of(
                "priority","HIGH","ttl",Math.clamp(ttlSeconds,1,3600)+"s")));
    }
    static Outcome classify(int code,String body,ObjectMapper json) {
        if(code>=200&&code<300)return Outcome.ACCEPTED;
        if(code==429||code>=500)return Outcome.TRANSIENT;
        try {
            JsonNode details=json.readTree(body).path("error").path("details");
            for(JsonNode detail:details) {
                if("type.googleapis.com/google.firebase.fcm.v1.FcmError".equals(detail.path("@type").asText())
                        &&"UNREGISTERED".equals(detail.path("errorCode").asText()))return Outcome.UNREGISTERED;
            }
        } catch(IOException ignored) { /* Provider diagnostics never reach logs or callers. */ }
        return code==401||code==403?Outcome.CONFIGURATION:Outcome.PERMANENT;
    }
}
