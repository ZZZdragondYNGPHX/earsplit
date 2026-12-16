package android.media.audiopolicy;
public class AudioPolicy {
    public native AudioPolicyConfig getConfig();
    public native IAudioPolicyCallback cb();
    public static class Builder {
        public Builder(android.content.Context context) { throw new UnsupportedOperationException(); }
        public native Builder setIsAudioFocusPolicy(boolean enabled);
        public native AudioPolicy build();
    }
}
