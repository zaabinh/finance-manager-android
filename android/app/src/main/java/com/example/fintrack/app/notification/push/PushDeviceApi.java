package com.example.fintrack.app.notification.push;

import com.google.gson.annotations.SerializedName;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface PushDeviceApi {
    final class Registration {
        @SerializedName("token")
        public final String token;
        @SerializedName("refreshToken")
        public final String refreshToken;
        @SerializedName("bindingId")
        public final String bindingId;

        public Registration(String token, String refreshToken, String bindingId) {
            this.token = token; this.refreshToken = refreshToken; this.bindingId = bindingId;
        }
        @Override public String toString() { return "Registration[redacted]"; }
    }
    @PUT("api/v1/notifications/devices/{installationId}")
    Call<Void> register(@Path("installationId") String installationId, @Body Registration body);
    @DELETE("api/v1/notifications/devices/{installationId}")
    Call<Void> unregister(@Path("installationId") String installationId, @Query("bindingId") String bindingId);
}
