package dev.sonora.spotify;

public enum ConnStatus {
    NO_CLIENT_ID("Spotify Client ID needed"),
    DISCONNECTED("Not connected"),
    AUTHORIZING("Waiting for Spotify login\u2026"),
    CONNECTED("Connected"),
    IDLE("Connected \u2013 nothing playing"),
    RECONNECTING("Connection lost \u2013 retrying"),
    RATE_LIMITED("Spotify rate limit \u2013 slowing down"),
    ERROR("Error");

    public final String label;
    ConnStatus(String label) { this.label = label; }
    public boolean connected() { return this == CONNECTED || this == IDLE || this == RECONNECTING || this == RATE_LIMITED; }
}
