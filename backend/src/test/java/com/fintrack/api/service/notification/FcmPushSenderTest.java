package com.fintrack.api.service.notification;

import static org.assertj.core.api.Assertions.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class FcmPushSenderTest {
    final ObjectMapper json=new ObjectMapper();
    Map<String,String> data() {return Map.of("version","1","notificationId",UUID.randomUUID().toString(),"type","BUDGET_WARNING","accountBindingId",UUID.randomUUID().toString(),"expiresAt","2026-12-07T05:00:00Z");}
    @Test void sendsAuthenticatedDataOnlyHttpV1WithBoundedTtl() throws Exception {
        var body=new AtomicReference<String>();var auth=new AtomicReference<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/messages:send",exchange->{body.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));auth.set(exchange.getRequestHeaders().getFirst("Authorization"));byte[] result="{\"name\":\"projects/test/messages/1\"}".getBytes(StandardCharsets.UTF_8);exchange.sendResponseHeaders(200,result.length);exchange.getResponseBody().write(result);exchange.close();});server.start();
        try {
            var sender=new FcmPushSender(json,HttpClient.newHttpClient(),URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/messages:send"),()->"test-oauth");
            Map<String,String> data=data();assertThat(sender.send("private-fcm-token",data,999999).outcome()).isEqualTo(PushSender.Outcome.ACCEPTED);
            JsonNode message=json.readTree(body.get()).path("message");
            assertThat(auth.get()).isEqualTo("Bearer test-oauth");assertThat(message.path("data").size()).isEqualTo(5);
            assertThat(message.path("data").path("accountBindingId").asText()).isEqualTo(data.get("accountBindingId"));
            assertThat(message.has("notification")).isFalse();assertThat(message.path("android").path("priority").asText()).isEqualTo("HIGH");
            assertThat(message.path("android").path("ttl").asText()).isEqualTo("3600s");
            assertThat(body.get()).doesNotContain("title","body","amountMinor","refreshToken","userId","createdAt");
        } finally {server.stop(0);}
    }
    @Test void payloadRejectsFinancialOrUnexpectedFields() {
        var values=new java.util.HashMap<>(data());values.put("body","private finance");
        assertThatThrownBy(()->FcmPushSender.payload("fcm",values,100)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void legacyKeysAndTtlAreClamped() {
        var old=new java.util.HashMap<>(data());old.put("userId","u");
        assertThatThrownBy(()->FcmPushSender.payload("fcm",old,100)).isInstanceOf(IllegalArgumentException.class);
        assertThat(((Map<?,?>)((Map<?,?>)FcmPushSender.payload("fcm",data(),0).get("message")).get("android")).get("ttl")).isEqualTo("1s");
    }
    @Test void parsesRetryAfterSecondsAndHttpDate() {
        var now=java.time.Instant.parse("2026-12-07T04:00:00Z");
        assertThat(FcmPushSender.parseRetryAfter("120",now)).isEqualTo(java.time.Duration.ofSeconds(120));
        assertThat(FcmPushSender.parseRetryAfter("Mon, 07 Dec 2026 04:01:00 GMT",now)).isEqualTo(java.time.Duration.ofSeconds(60));
        assertThat(FcmPushSender.parseRetryAfter("Mon, 07 Dec 2026 03:00:00 GMT",now)).isEqualTo(java.time.Duration.ZERO);
        assertThat(FcmPushSender.parseRetryAfter("soon",now)).isNull();assertThat(FcmPushSender.parseRetryAfter(null,now)).isNull();
    }
    @Test void transientResponseCarriesRetryAfter() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/m",e->{e.getResponseHeaders().add("Retry-After","7");e.sendResponseHeaders(429,-1);e.close();});server.start();
        try {
            var r=new FcmPushSender(json,HttpClient.newHttpClient(),URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/m"),()->"t").send("fcm",data(),100);
            assertThat(r.outcome()).isEqualTo(PushSender.Outcome.TRANSIENT);assertThat(r.retryAfter()).isEqualTo(java.time.Duration.ofSeconds(7));
        } finally {server.stop(0);}
    }
    @Test void mapsOnlyExplicitFcmUnregisteredErrorToDeviceDisable() {
        assertThat(FcmPushSender.classify(404,"{\"error\":{\"details\":[{\"@type\":\"type.googleapis.com/google.firebase.fcm.v1.FcmError\",\"errorCode\":\"UNREGISTERED\"}]}}",json)).isEqualTo(PushSender.Outcome.UNREGISTERED);
        assertThat(FcmPushSender.classify(404,"{\"error\":{\"status\":\"NOT_FOUND\"}}",json)).isEqualTo(PushSender.Outcome.PERMANENT);
        assertThat(FcmPushSender.classify(400,"{\"error\":{\"status\":\"INVALID_ARGUMENT\"}}",json)).isEqualTo(PushSender.Outcome.PERMANENT);
    }
    @Test void providerFailuresAreAllowlistedWithoutReflectingResponseContent() {
        for(int status:new int[]{429,500,503})assertThat(FcmPushSender.classify(status,"private-provider-content",json)).isEqualTo(PushSender.Outcome.TRANSIENT);
        for(int status:new int[]{401,403})assertThat(FcmPushSender.classify(status,"private-provider-content",json)).isEqualTo(PushSender.Outcome.CONFIGURATION);
        assertThat(FcmPushSender.classify(400,"bad json",json)).isEqualTo(PushSender.Outcome.PERMANENT);
    }
    @Test void disabledPushDoesNotReadCredentialsOrRequireProject() {
        var sender=new FcmPushSender(json,false,"");assertThat(sender.send("fcm",data(),100).outcome()).isEqualTo(PushSender.Outcome.CONFIGURATION);
    }
    @Test void enabledPushRejectsInvalidProjectWithoutLeakingConfiguration() {
        assertThatThrownBy(()->new FcmPushSender(json,true,"private invalid project")).isInstanceOf(IllegalStateException.class).hasMessage("Invalid notification FCM project configuration");
    }
}
