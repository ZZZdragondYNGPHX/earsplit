package android.media;
public final class AudioPlaybackConfiguration {
    public native int getPlayerInterfaceId();
    public native int getClientUid();
    public native int getClientPid();
    public native int getSessionId();
    public native int getPlayerState();
    public native int getPlayerType();
    public native AudioAttributes getAudioAttributes();
}
