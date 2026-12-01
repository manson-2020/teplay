# teplay 文档

## 先读

- [架构说明](ARCHITECTURE.md)：单源约束、组件分工、连接时序、画面/触控数据流、适配层。
- [CarPlay 认证资源导入](AUTHENTICATION_IMPORT.md)：`identity.pk8` / `certificate.p7b` 的获取、导入与校验。
- [特斯拉浏览器兼容](TESLA_HTTP.md)：私网地址、证书限制以及无 root / root 两种路由方式。

## 画面与浏览器

- [图片流回退](IMAGE_STREAM.md)：WebRTC 不可用时的 JPEG/WebP 路径与参数。
- [渲染方式](MEDIA_PRESENTATION.md)：原生 video / Canvas / WebGL 的取舍与实验状态。
- [WebRTC 恢复](WEBRTC_RECOVERY.md)：断流判定、重连与关键帧请求。
- [浏览器音频与 HTTPS](BROWSER_AUDIO.md)：伴音、麦克风与可信证书。
- [媒体会话](MEDIA_SESSION.md)：车机媒体键与元数据回传。
- [浏览器 URL 参数](URL_FLAGS.md)：`?manual=1`、`?diag=1` 等排障开关。

## 车机内的本机显示

- [CarPlay 手机内显示的触控复盘](CARPLAY_LOCAL_DISPLAY_TOUCH.md)：坐标系、安全区与 HID 事件的真机排查记录。

## 构建与发布

- [发布签名](RELEASE_SIGNING.md)
- [HTTPS 签名 CA](HTTPS_SIGNING_CA.md)
- [应用图标](APP_ICON.md)
