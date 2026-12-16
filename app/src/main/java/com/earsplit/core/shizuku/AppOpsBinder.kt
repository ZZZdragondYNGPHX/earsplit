package com.earsplit.core.shizuku

import android.app.AppOpsManager
import com.android.internal.app.IAppOpsService
import com.earsplit.core.ledger.FOCUS
import com.earsplit.core.ledger.PLAY
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

private val binderModes = mapOf(
    "allow" to AppOpsManager.MODE_ALLOWED,
    "ignore" to AppOpsManager.MODE_IGNORED,
    "deny" to AppOpsManager.MODE_ERRORED,
    "default" to AppOpsManager.MODE_DEFAULT,
    "foreground" to AppOpsManager.MODE_FOREGROUND,
)

internal fun binderMode(value: Int) = binderModes.entries.singleOrNull { it.value == value }?.key
    ?: throw UnknownModeException(value.toString())

internal class AppOpsBinder {
    private val service = checkNotNull(IAppOpsService.Stub.asInterface(
        ShizukuBinderWrapper(checkNotNull(SystemServiceHelper.getSystemService("appops")))))
    private val manager = AppOpsManager::class.java

    private fun code(op: String): Int {
        require(op == FOCUS || op == PLAY)
        val code = manager.getMethod("strOpToOp", String::class.java)
            .invoke(null, "android:${op.lowercase()}") as Int
        check(code >= 0) { "不支持 AppOps $op" }
        return code
    }

    fun read(pkg: String, uid: Int, op: String): String {
        val code = code(op)
        val packages = try {
            service.getOpsForPackage(uid, pkg, intArrayOf(code))
        } catch (_: NoSuchMethodError) {
            return rawMode(code, uid, pkg)
        }
        // getOpsForPackage 返回包级原值。没有该项时由当前系统计算默认值。
        for (item in packages.orEmpty().filterNotNull()) {
            check(item.javaClass.getMethod("getUid").invoke(item) == uid &&
                item.javaClass.getMethod("getPackageName").invoke(item) == pkg)
            val ops = item.javaClass.getMethod("getOps").invoke(item) as List<*>
            for (entry in ops.filterNotNull()) {
                if (entry.javaClass.getMethod("getOp").invoke(entry) == code)
                    return binderMode(entry.javaClass.getMethod("getMode").invoke(entry) as Int)
            }
        }
        return binderMode(manager.getMethod("opToDefaultMode", Integer.TYPE).invoke(null, code) as Int)
    }

    private fun rawMode(code: Int, uid: Int, pkg: String): String {
        check(service.getUidOps(uid, intArrayOf(code)).isNullOrEmpty()) { "存在 UID 覆盖，需查询包级模式" }
        // unsafeCheckOpRaw 对应的服务端接口在不同版本上有无 attributionTag 两种签名。
        val raw = IAppOpsService::class.java.methods.firstOrNull {
            it.name in setOf("checkOperationRaw", "unsafeCheckOpRaw") && it.parameterCount in 3..4
        }
        if (raw != null) {
            val args = arrayOf<Any?>(code, uid, pkg)
            return binderMode(raw.invoke(service, *args.copyOf(raw.parameterCount)) as Int)
        }
        // checkOperation 可能将 foreground 折算为 allow / ignore，无法反推时交给 Shell。
        val value = binderMode(service.checkOperation(code, uid, pkg))
        check(value != "allow" && value != "ignore") { "checkOperation 无法区分 foreground" }
        return value
    }

    fun write(pkg: String, uid: Int, op: String, mode: String) {
        service.setMode(code(op), uid, pkg, binderModes.getValue(originalMode(mode)))
    }
}
