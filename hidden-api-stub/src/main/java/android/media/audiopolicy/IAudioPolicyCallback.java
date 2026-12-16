package android.media.audiopolicy;
import android.media.AudioFocusInfo;
import android.os.*;

public interface IAudioPolicyCallback extends IInterface {
    void notifyAudioFocusGrant(AudioFocusInfo info, int result);
    void notifyAudioFocusLoss(AudioFocusInfo info, boolean notified);
    void notifyAudioFocusRequest(AudioFocusInfo info, int result);
    void notifyAudioFocusAbandon(AudioFocusInfo info);
    void notifyMixStateUpdate(String id, int state);
    void notifyVolumeAdjust(int adjustment);
    void notifyUnregistration();
    abstract class Stub extends Binder implements IAudioPolicyCallback {
        public native IBinder asBinder();
    }
}
