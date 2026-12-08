package com.fintrack.api.service.notification;

import java.time.Duration;
import java.util.Map;

public interface PushSender {
    default Outcome prepare() { return Outcome.ACCEPTED; }
    Result send(String token,Map<String,String> data,long ttlSeconds);
    enum Outcome { ACCEPTED, UNREGISTERED, TRANSIENT, PERMANENT, CONFIGURATION }
    /** retryAfter is only set for transient provider responses that carried a usable Retry-After. */
    record Result(Outcome outcome,Duration retryAfter) {
        public static Result of(Outcome outcome) { return new Result(outcome,null); }
    }
}
