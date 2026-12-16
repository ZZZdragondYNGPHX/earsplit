package android.media;
import android.os.*;
import java.util.List;

public interface IPlaybackConfigDispatcher extends IInterface {
    void dispatchPlaybackConfigChange(List<AudioPlaybackConfiguration> configs, boolean flush);
    abstract class Stub extends Binder implements IPlaybackConfigDispatcher {
        public native IBinder asBinder();
    }
}
