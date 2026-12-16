package android.media;
public final class AudioFocusInfo {
    public native String getClientId();
    public native int getClientUid();
    public native String getPackageName();
    public native AudioAttributes getAttributes();
    public native int getGainRequest();
    public native int getLossReceived();
}
