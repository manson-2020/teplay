# Release 构建与签名

teplay 的 release 包在本地构建：签名密钥和 CarPlay 认证资源都在 `.local/` 下，
不进入版本库（`.gitignore` 已忽略）。两者相互独立——签名只保证安装来源可信，
CarPlay 认证资源才决定 iPhone 能否与这台安卓手机配对。

## 一、放置本地资源

```
.local/
├── release-env.sh              # 签名环境变量，构建前 source
├── teplay-release.keystore     # PKCS12 密钥库，别名 teplay
├── https_cert.zip              # 车机浏览器 HTTPS 证书（fullchain.pem + privkey.pem）
└── auth-assets/
    └── offline-mfi/
        ├── identity.pk8        # CarPlay 设备身份私钥
        └── certificate.p7b     # 对应的 Apple 签发证书
```

`.local/release-env.sh` 内容：

```sh
export ANDROID_KEYSTORE_PATH="$PWD/.local/teplay-release.keystore"
export ANDROID_KEYSTORE_PASSWORD="..."
export ANDROID_KEY_ALIAS="teplay"
export ANDROID_KEY_PASSWORD="..."
```

`app/build.gradle.kts` 从这四项读取签名配置，不会在构建脚本里硬编码密码。
`preBuild` 会执行 `rejectBundledCredentials`：只允许上面显式列出的
`offline-mfi/identity.pk8`、`offline-mfi/certificate.p7b` 以及可选的
`web-tls/emudhra-ca.pem` 进入 `assets/`，其它任何 `.pk8/.p7b/.pem/.jks/.keystore`
都会让构建失败，避免误提交证书。

## 二、构建

```sh
cd teplay
source .local/release-env.sh
mise exec java@25 -- ./gradlew :app:assembleProvisionedRelease
```

`assembleProvisionedRelease` = `assembleRelease` + 逐字节校验 APK 内的认证资源，
产物为 `app/build/outputs/apk/release/app-release.apk`。
只想编译、不校验时可以只跑 `:app:assembleRelease`，但交付前应走 provisioned 任务。

release 变体需要单独编译 native 库（`.cxx/RelWithDebInfo`），首次构建会重新拉取
mbedtls 与 libdatachannel，耗时明显长于后续增量构建。ABI 只保留 `arm64-v8a`。

## 三、验签

```sh
~/Library/Android/sdk/build-tools/36.0.0/apksigner verify --print-certs \
  app/build/outputs/apk/release/app-release.apk
```

当前密钥的 SHA-256 证书指纹（公开信息）：

```text
60:2C:43:09:86:89:F6:D1:9B:33:98:DC:D5:B7:F0:A8:13:4F:19:F4:D3:9E:AC:39:BD:3C:7E:EB:26:C2:D8:1D
```

指纹来自 wheelplay 时期的同一把密钥，别名已由 `wheelplay` 改为 `teplay`，密钥材料未变。

## 四、安装注意

- release 的 `applicationId` 是 `com.manson.teplay`，debug 是 `com.manson.teplay.debug`，两者可以共存。
- 换了签名密钥的旧包必须先卸载再安装，卸载会清除应用数据（含已保存的 iPhone 配对信息）。
- 签名相同不等于认证资源相同；更换 `identity.pk8` / `certificate.p7b` 后，
  iPhone 端需要重新信任该设备。

密钥库与密码请离线备份，`GitHub Secrets` 不能替代可恢复的备份。
