# teplay 架构说明

本文描述 teplay 的运行结构：为什么只保留一条 CarPlay 链路、各层职责、连接时序，以及车机浏览器侧的数据流。所有路径以仓库根目录为准。

## 1. 设计约束

teplay 只解决一个问题：**让 iPhone 的 CarPlay 出现在特斯拉车机浏览器里**。因此架构上有三条硬约束：

1. **单一输入源。** 进程内只有 CarPlay 一种投影源。没有源注册表、没有切换器、没有插件。
2. **协议层与 UI 层解耦。** CarPlay 协议（`engine/`）不知道网页、Compose 或 Android 控件的存在；浏览器层（`host/` 的 web 包）不知道 AirPlay 的内部细节。
3. **一个会话、多个观察者。** 手机与车机可以同时看同一路画面（本机显示 + 浏览器），但只有一个 `CarPlayController`。

## 2. 进程与组件

```
┌───────────────────────────── Android 进程 ─────────────────────────────┐
│                                                                        │
│  TeplayActivity（控制台）                                                │
│    ├─ 地址展示 / 无线·USB 连接 / 选择 iPhone / 设置入口                    │
│    ├─ SettingsViewModel + SettingsActions（偏好，不含源切换/插件）         │
│    └─ 认证导入、证书导入、诊断导出                                        │
│                                                                        │
│  TeplaySessionService（前台服务）                                         │
│    ├─ WebSession.start()         局域网 HTTP/HTTPS 监听                  │
│    ├─ CarPlayMediaSessionBridge  Android MediaSession / 通知媒体控制      │
│    └─ PARTIAL_WAKE_LOCK          后台保活                                │
│                                                                        │
│  CarPlayHostActivity（会话宿主）                                          │
│    ├─ CarPlayController          AirPlay + IAP2 + MFi 编排              │
│    ├─ AndroidMediaSink           视频解码 / 音频输出 / 麦克风上行          │
│    └─ 连接对话框（无线等待、USB 引导、失败重试）                            │
│                                                                        │
│  CarPlayBackgroundSession（进程内句柄）                                   │
│    └─ 把 CarPlay 会话适配成 CarPlaySourceSession 并 adopt 进              │
│       projectionSessions（触控 / 媒体 / 夜间模式的唯一契约）               │
│                                                                        │
│  WebSession（浏览器侧）                                                   │
│    ├─ /            页面 + 资源 + i18n                                   │
│    ├─ /stream      WebRTC 信令或图片流（同源 + token）                    │
│    ├─ /control     触控、媒体按钮、夜间模式、显示器尺寸上报                 │
│    └─ 浏览器信任表  记住首次访问的设备，可改名 / 吊销                      │
└────────────────────────────────────────────────────────────────────────┘
```

依赖方向：`app → host → engine`，`host → design`。`host` 内的 `com.shilapi.xcertplay.*` 是宿主侧协议桥（Web 服务、WebRTC、媒体、浏览器桥），`com.manson.teplay.*` 是产品层（Activity、设置、Compose UI）。

## 3. 连接时序

### 3.1 有线（USB）

```
USB_DEVICE_ATTACHED
  → TeplayActivity.handleUsbConnectionIntent()
  → connect(false) → CarPlayHostActivity
  → IphoneUsbHost 枚举配置 → usbmux 建立 → Lockdown 配对
  → MFi 认证（MfiRuntime / identity.pk8 + certificate.p7b）
  → IAP2 会话建立（车机信息、显示能力）
  → AirPlay 屏幕流开始（RTSP + 加密视频帧）
  → CarPlayBackgroundSession.store() → projectionSessions.changed()
  → WebSession 推流到浏览器
```

### 3.2 无线

```
蓝牙配对（一次性，TeplayPreferences 记住 iPhone 地址）
  → connect(true)
  → 热点检查（车机热点需已开启；否则给出跳转提示）
  → Wi-Fi Direct 或手动热点建立链路
  → WirelessConnectionProof / 首包看门狗确认对端可达
  → 之后的 MFi / IAP2 / AirPlay 流程与有线一致
```

无线失败不会静默卡死：`WirelessRecoveryBudget` 限制重试次数，`FirstTcpWatchdog` 兜底超时，失败后回到控制台并给出可执行的原因（认证缺失、热点未开、蓝牙未配对）。

## 4. 画面与触控数据流

### 4.1 下行（画面）

```
AirPlay ScreenStream（H.264 / HEVC 访问单元）
  → CarPlayController 解密 / 重组
  → AndroidMediaSink
      ├─ 硬件解码 → Surface（本机显示）
      └─ 编码直通 → WebVideoSource
            ├─ RtcVideoStream（libdatachannel，teplay-rtc.so）
            └─ ImageFrameEncoder（JPEG/WebP 兼容流）
  → 浏览器 app.js
      ├─ video-renderer.js（原生 video / Canvas / WebGL）
      └─ rtc-receiver.js / jpeg-presenter.js
```

浏览器优先 WebRTC；车机浏览器不支持时自动退化为图片流。分辨率、码率、帧率由 **设置 → 画面** 决定，并在会话开始时下发给 `AirPlayDisplaySettings`。

### 4.2 上行（触控）

```
浏览器 pointer 事件（多指）
  → /control 触控消息
  → WebSession.touch → projectionSessions.touch → CarPlaySourceSession.touch
  → CarPlayController.sendTouch → CarPlayTouchMapper
  → AirPlay HID（带按下/移动/释放与指针身份）
```

`TouchLease` 负责租约：焦点丢失、页面隐藏、长按超时都会主动释放所有手指，避免车机上出现“按住不放”的幽灵触控。

### 4.3 音频与定位

| 方向 | 默认 | 可选 |
| --- | --- | --- |
| 扬声器 | 安卓本机（`AndroidMediaSink`） | 浏览器 Web Audio（`BrowserAudioBridge`） |
| 麦克风 | 安卓本机麦克风 | 浏览器麦克风（需 HTTPS） |
| 定位 | iPhone 自身 GPS | 安卓定位或浏览器定位（`AndroidCarPlayLocationProvider`） |

## 5. 浏览器会话与信任

- 页面加载即自动连接：`/` 返回页面，`app.js` 携带记住的凭据请求 `/stream`。
- 首次访问自动信任，设备写入 `RememberedBrowsers`（上限 32 台）；`设置 → 浏览器 → 连接过的设备` 可改名、吊销。
- 会话令牌 + 同源校验保护 `/stream`；`?manual=1` 回到配对码页面用于排障，`?diag=1` 打开诊断面板。
- 浏览器上报像素尺寸、刷新率与 H.265 支持，`WebSession` 据此调整画面尺寸与编码策略。

## 6. 状态与失败处理

| 状态 | 判定 | 表现 |
| --- | --- | --- |
| `serverRunning` | `WebSession.running` | 首页显示地址，浏览器可打开 |
| `connecting` | `CarPlayBackgroundSession.hasSession()` 且未出画 | 状态胶囊橙色“正在连接 iPhone…” |
| `streaming` | `CarPlayBackgroundSession.isStreaming()` | 绿色“CarPlay 已连接”，可断开 |
| 认证缺失 | `TeplayBootstrap.ensure()` 抛错 | 红色提示 + 导入入口，连接按钮禁用 |
| 会话失败 | `ProjectionFailure` | 控制台与浏览器同时提示具体原因 |

`projectionSessions` 的清理有明确的完成语义：会话结束会先 `ended()` 再释放资源，避免浏览器在旧会话仍在解码时收到新流。

## 7. 适配层

| 适配点 | 实现位置 | 说明 |
| --- | --- | --- |
| 显示尺寸 | `CarPlayResolutionSlot`、`CarPlayDisplayScale` | 720P/1080P 档位，按车机上报像素自适应 |
| 安全区 | `CarPlaySafeMargins`、`SafeAreaDialog` | 每个分辨率槽位独立边距，避免被车机 UI 遮挡 |
| 编码 | `AirPlayPersistence.loadHevcEnabled`、`VideoCodec` | H.264 默认，HEVC 需浏览器支持 |
| 音频路由 | `CarPlayMicrophoneSource`、`BrowserAudioBridge` | 本机 / 浏览器可切换 |
| 车机兼容 | `TeslaHttpCompatibility` | 私网地址映射、VPN 或热点路由 |
| 屏幕记忆 | `CarPlayScreenMemory` | 记住每块车机屏的尺寸与边距 |

## 8. 与上游的差异

| 上游能力 | teplay 处理 |
| --- | --- |
| 源选择与源注册（`registerProjectionSources`） | 收敛为空实现，仅保留 CarPlay 会话 adopt |
| Android Auto / CarLife / VNC / 虚拟桌面 | 删除源码、测试、依赖与设置项 |
| 投影插件框架（Plugin APK、CarLink） | 删除模块、AIDL、插件设置页 |
| 诊断合成源 | 删除；保留诊断**报告导出**用于排障 |
| WheelPlay 品牌与 `moe.feng` 包名 | 全部改为 `com.manson.teplay` / `Teplay*` |
| 绿色主题 | 改为 CarWithin 的深色 + iOS 蓝强调色 |
