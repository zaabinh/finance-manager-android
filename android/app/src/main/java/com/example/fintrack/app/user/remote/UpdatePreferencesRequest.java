package com.example.fintrack.app.user.remote;

public class UpdatePreferencesRequest {
    public final String timeZone;

    public UpdatePreferencesRequest(String timeZone) {
        this.timeZone = timeZone;
    }
}
