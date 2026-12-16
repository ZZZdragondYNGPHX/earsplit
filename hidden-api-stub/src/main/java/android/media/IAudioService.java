package android.media;
import android.media.audiopolicy.*;
import android.os.*;
import java.util.List;

public interface IAudioService extends IInterface {
    void registerPlaybackCallback(IPlaybackConfigDispatcher dispatcher);
    void unregisterPlaybackCallback(IPlaybackConfigDispatcher dispatcher);
    List<AudioPlaybackConfiguration> getActivePlaybackConfigurations();
    void unregisterAudioPolicy(IAudioPolicyCallback callback);
    void setFocusRequestResultFromExtPolicy(AudioFocusInfo info, int result, IAudioPolicyCallback cb);
    int dispatchFocusChange(AudioFocusInfo info, int change, IAudioPolicyCallback cb);
    abstract class Stub extends Binder implements IAudioService {
        public static native IAudioService asInterface(IBinder binder);
    }
}
