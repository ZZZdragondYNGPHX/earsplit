<p align="center">
  <img src="assets/icon.svg" width="76" height="76" alt="EarSplit Icon">
</p>

<h1 align="center">EarSplit（双耳分流器）</h1>

<p align="center">
  <b>无需 Root · 基于 Shizuku + 原生 DynamicsProcessing 的 Android 双耳音频分流与无声同播工具</b><br>
  支持同时播放多个第三方 App，自由将音频路由至 <b>左耳 / 右耳 / 正常 / 静音</b>，边听歌边看无声视频/直播不互相打断。
</p>

---

## 核心特性

- **四态物理声道控制（`左耳` / `正常` / `右耳` / `静音`）**：
  - 基于 Android 原生 `android.media.audiofx.DynamicsProcessing`（0 频段最小 DSP 管线，规避 Android 15–17 AIDL Audio HAL 频段裁剪问题），通过独立调节双声道 `InputGain` 实现物理单侧静音或双侧静音。
  - 支持切歌、换视频、暂停恢复与蓝牙耳机重连自动同步/自愈，内置系统音效抢权监测与静默禁用自动恢复。
- **多应用自由同播（双焦点引擎）**：
  - **优先引擎**：通过 Shizuku 注册 AOSP 外部音频焦点策略（`External AudioFocusPolicy`），直接批准已允许应用的焦点请求而不打断正在播放的音乐（同时保留来电、通话、闹钟的正常打断，退出即随 Binder 自动注销、零残留）。
  - **自动降级**：若个别 ROM 拦截外部焦点策略，无缝降级为单应用 `TAKE_AUDIO_FOCUS ignore`（先落盘记录原始模式，退出/强杀/冷启动均精准按原值还原，严禁 `appops reset` 误伤其他权限）。
- **预先批准任意已安装 App**：
  - 支持点击 `+ 添加应用` 提前把视频/直播/浏览器 App 加入列表，配置默认声道或静音 + 允许同播，点开即生效，避免刚打开视频瞬间打断音乐。
- **Shizuku 多级自动降级（面向 Android 10–17 演进）**：
  - 自动按 `L1 UserService`（事件推送 + `linkToDeath` 异常自动回滚）→ `L2 DirectBinder` → `L3 ShellFallback` 平滑降级。
  - 支持通过 Shizuku 一次性授予 **持久 `DUMP` 权限**（可选应急模式）：即便 Shizuku 意外停止或重启后暂未激活，仍可尝试本地降级维持左右耳/静音分流。
- **MD3E（Material 3 Expressive）极简控制台与权限引导**：
  - 采用 Jetpack Compose + Material 3 Expressive 动效与动态取色，内置「权限与运行准备」引导卡，一键弹窗申请权限或一键直达系统设置。
  - 常驻通知栏提供「一键恢复全部」，无需切回 App 即可彻底还原所有设置。
- **内置开发者日志与排障报告**：
  - 顶栏一键打开实时分级日志中心，支持手动抓取 `AudioFlinger` 深度诊断、一键复制或导出 `.txt` 排障报告，方便反馈各机型/ROM 兼容问题。

---

## 快速开始

1. 前往 [Releases](https://github.com/ZZZdragondYNGPHX/earsplit/releases) 下载最新 `EarSplit-*-release.apk` 并安装（要求 Android 9 / API 28 及以上）。
2. 安装并激活最新 **Shizuku（推荐 v13.6.0+）**。
   > **提示**：Shizuku 激活后，日常使用**不需要连 Wi-Fi**，用 4G/5G 流量或划掉 Shizuku 卡片均可正常使用；仅手机重启后通过无线调试重新激活的那几秒需要连接 Wi-Fi（或电脑 USB）。
3. 打开 **EarSplit**，按首页 **「权限与运行准备」** 清单依次点击完成授权：
   - 授权 **Shizuku**（核心）；
   - 开启 **忽略电池优化**（强烈推荐，防止国产 ROM 后台冻结）；
   - 开启 **通知权限**（用于在通知栏一键恢复全部）；
   - 可选点击 **一键持久化 DUMP** 作为无 Shizuku 应急降级；
   - 点击下方快捷入口，在系统声音设置中**关闭空间音频 / 全息音频 / 杜比全景声 / DeepX 等系统音效**（避免抢占控制权或空间串扰导致单耳漏音）。
4. 点击 **「开启双耳分流」**，播放音乐/视频或点击 `+ 添加应用`，自由切换 `左耳 / 正常 / 右耳 / 静音` 与 `允许同时播放`。

---

## 已知边界与安全承诺

- **单侧静音 ≠ 单声道混音（Mono Downmix）**：`DynamicsProcessing` 每个声道为独立增益链，左/右耳模式会保留对应单侧声道并静音另一侧（极端分轨立体声会丢失另一侧信息）。
- **低延迟/硬件直通音频流**：部分游戏或开启高清直出的本地播放器走 `AAudio (MMAP)` / `DIRECT` / `OFFLOAD` 绕过软件混音器，App 会自动识别并标记「直通流」；静音模式下可启用「强力静音（AppOps）」兜底。
- **最小权限与隐私边界**：
  - **不申请** `RECORD_AUDIO`（录音）、`MediaProjection`（录屏）、`WRITE_SECURE_SETTINGS`、`RECEIVE_BOOT_COMPLETED`。
  - **不修改**任何全局系统设置，不冻结或卸载系统组件；所有修改过的权限均持久化记账并支持一键/崩溃自动还原。

---

## 问题反馈与日志导出

若在你的机型/ROM 上遇到声道不生效、焦点抢断或异常降级，请：
1. 点击 EarSplit 右上角 **「开发者日志」** 图标；
2. 点击 **「抓取 AudioFlinger 诊断」**；
3. 点击 **「复制完整报告」** 或 **「导出分享 (.txt)」**，提交至 [Issues](https://github.com/ZZZdragondYNGPHX/earsplit/issues) 即可快速定位。

> **隐私提示**：排障报告包含设备型号/系统指纹、已托管应用包名与名称、活跃音轨及运行日志，公开提交 Issue 前请按需删去或脱敏你不希望公开的应用包名与设备指纹。

---

## 从源码构建

环境要求：JDK 17、Android SDK（Platform 36 / Build-Tools 36.0.0）。

```bash
./gradlew :app:assembleDebug
```

---

## 致谢

- 特别感谢 **[LINUX DO](https://linux.do/)** 社区的支持与交流氛围！
- 感谢 [Shizuku](https://github.com/RikkaApps/Shizuku) 及 Android 开源音频生态项目带来的启发。
