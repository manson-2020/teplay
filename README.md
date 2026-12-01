# teplay

**iPhone → 安卓中转 → 特斯拉车机浏览器** 的 CarPlay 投送器。

teplay 让一台安卓手机接管 iPhone 的 CarPlay 会话，把画面与触控通过本地网页转送给车机浏览器。车机端不需要安装 App、不需要扫码、不需要配对码——在特斯拉浏览器里打开地址即可。

> 本工程以 [WheelPlay](https://github.com/fython/wheelplay) 的 CarPlay 链路为基础，**删除了所有非 CarPlay 的连接模式**（Android Auto、CarLife、VNC、安卓虚拟桌面、诊断信号源、投影插件、ICCOA CarLink），并按 [CarWithin](https://github.com/xmz28/CarWithin) 的深色磨砂卡片风格重做了界面与交互。

---

## 1. 目标链路

```
┌────────────┐   CarPlay (USB / 无线)   ┌──────────────────────┐   局域网 HTTP/HTTPS   ┌──────────────────┐
│  iPhone    │ ───────────────────────▶ │  安卓手机 · teplay    │ ────────────────────▶ │ 特斯拉车机浏览器  │
│  CarPlay   │ ◀─────────────────────── │  H.264 + 触控回传     │ ◀──────────────────── │ 画面 + 触控       │
└────────────┘      IAP2 / AirPlay      └──────────────────────┘      WebRTC / 图片流    └──────────────────┘
```

- **上游**：teplay 扮演 CarPlay 车机（head unit），完成 MFi 认证、AirPlay 屏幕流、IAP2 触控与音频。
- **下游**：teplay 起一个局域网 Web 服务，把画面编码成 WebRTC H.264 或 JPEG/WebP 图片流，浏览器回传触控坐标。
- **车机端**：任意现代浏览器；针对特斯拉浏览器对私网地址/证书的限制，内置兼容模式（无 root 的 VPN 路由或 root 热点路由）。

## 2. 目录结构

```
teplay/
├── app/                     Android 应用壳：applicationId、签名、打包入口
├── host/                    CarPlay 主机层（原 WheelPlay 的 common）
│   ├── src/main/java/
│   │   ├── com/manson/teplay/          控制台 UI、设置、前台服务、CarPlay 显示/连接页
│   │   │   ├── TeplayActivity.kt       唯一入口：地址、连接、设置
│   │   │   ├── CarPlayHostActivity.kt  CarPlay 会话宿主 + 连接对话框
│   │   │   ├── TeplaySessionService.kt 前台服务：Web 服务、媒体会话、WakeLock
│   │   │   ├── settings/               设置分类（画面/音频/车辆/浏览器/网络/认证/帮助）
│   │   │   └── ui/                     CarWithin 风格 Compose 控制台
│   │   └── com/shilapi/xcertplay/      Web 服务、WebRTC、媒体与浏览器桥接（宿主侧）
│   ├── src/main/assets/web/            车机浏览器页面（app.js / style.css / index.html）
│   └── src/main/cpp/                   libdatachannel 绑定（teplay-rtc）
├── engine/                  CarPlay 协议引擎（原 WheelPlay 的 shared）
│   └── src/main/java/com/shilapi/xcertplay/
│       ├── airplay/            AirPlay 屏幕流、RTSP、加密、触控槽、配对
│       ├── iap2/               IAP2 消息与会话（车型信息、媒体元数据）
│       ├── mfi/                MFi 认证客户端
│       ├── transport/          USB（usbmux/NCM）、无线、蓝牙、I2C、Lockdown
│       ├── network/            Bonjour、热点/VPN 路由、Tesla HTTP 配置
│       ├── orchestration/      CarPlayController：连接编排、看门狗、恢复预算
│       ├── media/              视频解码队列、音频缓冲、麦克风上行、媒体控制
│       ├── projection/         投影运行时（单源：CarPlay）
│       └── location/           车机定位注入
├── design/                  Compose 设计令牌（调色板与 Material 主题）
├── docs/                    架构、认证导入、Tesla 兼容、音频、URL 参数等说明
├── scripts/ test/           浏览器页开发夹具与检查（Node，不需要 Android SDK）
└── gradle/                  Gradle Wrapper 与版本目录
```

模块依赖是单向的：`app → host → engine`，`host → design`。

## 3. 快速开始

### 3.1 准备

| 项 | 要求 |
| --- | --- |
| 安卓主机 | Android 9（API 28）及以上 |
| iPhone | 支持 CarPlay 的机型 |
| 车机 | 能访问局域网的可现代浏览器（特斯拉 MCU2/MCU3 浏览器） |
| 认证资源 | `identity.pk8` + `certificate.p7b`（公开构建不内置，需自行导入） |

### 3.2 构建并导入认证

```sh
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

安装后打开 teplay → **设置 → 认证** → 导入 `identity.pk8` 与 `certificate.p7b`；也可以直接导入一个兼容的 DiPlay APK 由应用自行抽取。资源只落在应用私有目录，不会上传。

### 3.3 三步连接

1. 打开 teplay，确认首页显示形如 `192.168.x.x:8080` 的地址；
2. 让车机与手机处于同一网络（手机热点或车机热点），在**车机浏览器**打开该地址；
3. 回到手机点 **无线连接**（先蓝牙配对一次）或 **USB 连接**，在 iPhone 上确认 CarPlay，车机页面自动出画。

> 车机页面打开即连，无需扫码或输入配对码。首次访问的浏览器会被记住；可在 **设置 → 浏览器 → 连接过的设备** 中改名或吊销。

## 4. CarPlay 适配要点

| 主题 | 说明 |
| --- | --- |
| 认证 | 未导入认证资源时，Web 服务与浏览器页照常工作，仅 CarPlay 会话提示缺失。 |
| 有线 | USB 走 usbmux + NCM，自动识别 iPhone 并触发 CarPlay。 |
| 无线 | 蓝牙配对建立信任后，通过 Wi-Fi Direct / 手动热点建立数据通道；支持失败重建与恢复预算。 |
| 画面 | 默认 H.264；可选 HEVC、分辨率档位与安全边距；按车机屏幕上报的像素尺寸自适应。 |
| 触控 | 浏览器多指坐标 → `CarPlayTouchMapper` → AirPlay HID 事件；支持按住/拖动与释放补偿。 |
| 音频 | 默认安卓本机出声；可选浏览器伴音（Web Audio）与麦克风回传（需 HTTPS）。 |
| 定位 | 默认使用 iPhone 自身定位；可切换为安卓定位或浏览器定位。 |
| 兼容 | 特斯拉浏览器对私网地址/自签证书有限制时，可启用无 root VPN 或 root 热点路由。 |

## 5. 明确不做的事

teplay 只保留 CarPlay 一种输入源。以下能力已从工程中移除，且不会以隐藏开关的形式回归：

- Android Auto（USB AOA / Head Unit Server / 同机模式）
- 百度 CarLife（本机 / Wi-Fi / USB）
- VNC 远程桌面
- 安卓虚拟桌面（Shizuku / UserService）
- 诊断用合成信号源（H.264 / Surface / framebuffer）
- 第三方投影插件（Plugin APK、CarLink / ICCOA）
- 首页「切换输入源」与相关状态机

## 6. 开发

```sh
# Android 侧
./gradlew :host:compileDebugKotlin        # 只编译 Kotlin，最快
./gradlew :app:assembleDebug              # 完整 APK（首次会拉取并编译 libdatachannel）
./gradlew :host:testDebugUnitTest :engine:testDebugUnitTest

# Release（签名 + CarPlay 认证资源 + HTTPS 证书，见 docs/RELEASE_SIGNING.md）
source .local/release-env.sh
./gradlew :app:assembleProvisionedRelease

# 浏览器页（无需 Android SDK）
npm ci
npm run check        # app.js 语法检查
npm test             # 浏览器页单元测试
npm run demo         # 本地模拟页面 http://localhost:8081（?manual=1 可用配对码 123456）
```

工具链：JDK 25、Gradle 9.3.1 / AGP 9.1.0、Android SDK 36、NDK 28.2、Node 22+。

## 7. 安全与隐私

- 局域网 HTTP 为明文传输，请只在可信网络（车辆热点或家庭 Wi-Fi）使用，不要暴露到公网。
- 可选 HTTPS：设置内导入自定义证书或使用内置自签证书；浏览器麦克风/定位要求可信 HTTPS。
- 认证资源与证书私钥只保存在应用私有目录，并排除在备份之外。
- 首次访问自动信任意味着同网段任何能打开地址的浏览器都能看到画面并回传触控；请使用隔离热点，并在 **设置 → 浏览器 → 连接过的设备** 中及时吊销陌生设备。

## 8. 许可与致谢

- 沿用上游 AGPL-3.0 许可与第三方声明，详见 [LICENSE](LICENSE) 与 `docs/licenses/`。
- CarPlay 协议实现来自 DiPlay / xcertplay 上游；UI 视觉参考 CarWithin；WebRTC 依赖 libdatachannel（见 `host/src/main/assets/webrtc-licenses.txt`）。
