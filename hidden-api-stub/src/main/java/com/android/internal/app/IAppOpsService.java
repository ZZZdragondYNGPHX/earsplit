package com.android.internal.app;
import android.os.*;
public interface IAppOpsService extends IInterface {
    int checkOperation(int op, int uid, String packageName);
    java.util.List<?> getOpsForPackage(int uid, String packageName, int[] ops);
    java.util.List<?> getUidOps(int uid, int[] ops);
    void setMode(int op, int uid, String packageName, int mode);
    abstract class Stub extends Binder implements IAppOpsService {
        public static native IAppOpsService asInterface(IBinder binder);
    }
}
