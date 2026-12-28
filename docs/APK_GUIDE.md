# Android APK 安装、打包与注册教程

一句话结论：**只是下载安装 APK 使用，不需要注册任何开发者账号，也不需要证书**；首次打开 APK 用邮箱验证码注册/登录云端笔记账号即可（不想注册可继续使用电脑本地版，完全免登录）。只有在「自己用 uni-app 原生打包」或「上架应用市场」时，才需要对应的注册与资质。

## 一、先分清四种场景，需要注册什么一目了然

| 场景 | 需要注册什么 | 需要付费吗 | 适用人群 |
| --- | --- | --- | --- |
| 下载 APK 直接安装使用 | **不用注册任何开发账号**；首次打开用邮箱验证码注册/登录云端账号（可选） | 免费 | 普通用户 |
| 自己重新打包签名 APK | **不用向任何平台注册**；用 `keytool` 生成自签名证书即可 | 免费 | 拿到源码自己编译 |
| 用 DCloud / HBuilderX 打原生 App | 注册 **DCloud 账号** + 实名认证 + 申请 **AppID** + 生成 Android 签名证书 | 免费（云打包有次数限制） | uni-app 开发者 |
| 上架华为/小米/OPPO/vivo/应用宝 | 各市场**开发者账号**（个人身份证或企业营业执照）+ **软件著作权** + **工信部 App 备案** | 个人市场多为免费；软著可自申请（免费，约 30 工作日）或代办 | 正式公开发布 |
| 上架 Google Play | **Google 开发者账号**（一次性 $25）+ 数据安全表单 + 目标 API 级别达标 | $25 一次性 | 海外发布 |

> 当前官网提供的 APK 是我们已经构建并签好名的版本，**你不需要做上面任何注册**，直接下载安装即可。

## 二、Android 手机安装 APK 教程（无需注册）

1. 用手机浏览器打开 `https://vaultflow.shmilylyp.cn/`，自动识别到 Android 后点「下载 Android APK」，或在「更多版本与校验」里点「下载 APK (.apk)」。
2. 下载完成后点开文件。若系统提示「禁止安装未知来源应用」，点「设置」→ 打开该浏览器或文件管理器的**允许安装未知应用**开关，再返回安装。
3. 安装完毕打开「VaultFlow · 墨流」，输入邮箱获取验证码完成注册/登录，即可开始使用云端笔记；电脑端登录同一账号并开启同步后，笔记自动保持一致。
4. 拍照识图、录音转文字首次使用时，按弹窗允许相机与麦克风权限即可。
5. 校验文件完整性（可选）：下载同目录的 `.sha256` 文件，在手机或电脑上比对 SHA-256 值。

**鸿蒙手机能不能装 APK？**
- **HarmonyOS 4 / EMUI 及更早版本**：兼容 Android APK，可以直接安装上面的 APK。
- **HarmonyOS NEXT（鸿蒙 5 及以上）**：不再兼容 Android APK，请用官网「打开鸿蒙版 · 注册登录」，在浏览器菜单选「添加到桌面」，即可像 APP 一样全屏启动，无需证书、无需注册开发者账号。

## 三、自己从源码打包 APK（无需注册开发者账号）

仓库已内置 `apps/android` 原生壳工程与 `.github/workflows/android-apk.yml`，构建自动化完成。

### 方式 A：GitHub Actions 一键构建（推荐，不用装环境）

1. 打开仓库 `https://github.com/shmilylyp/VaultFlow` → **Actions** → **Android APK Build** → **Run workflow**，选 `main` 分支运行。
2. 构建完成后在 Artifacts 下载 `vaultflow-android-apk`，或在 Release `v1.4.1` 下载 `VaultFlow_1.4.1_android.apk`。
3. CI 会自动用 `keytool` 生成自签名证书并签名，下载即可安装。

### 方式 B：本机构建（Windows / macOS / Linux）

前置工具：**JDK 17**、**Android SDK**（Platform 35 + Build-Tools 35.0.0）、**Gradle 8.7**。都不需要注册账号。

```bash
# 1. 生成自签名证书（密码请自己保存，后续升级必须沿用同一证书）
keytool -genkeypair -v -keystore vaultflow.jks -alias vaultflow \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass 你的密码 -keypass 你的密码 \
  -dname "CN=VaultFlow, OU=Mobile, O=VaultFlow, L=Shanghai, S=Shanghai, C=CN"

# 2. 设置 Android SDK 路径后构建
export VAULTFLOW_KEYSTORE=/绝对路径/vaultflow.jks
export VAULTFLOW_STORE_PASSWORD=你的密码
export VAULTFLOW_KEY_ALIAS=vaultflow
export VAULTFLOW_KEY_PASSWORD=你的密码
cd apps/android
gradle assembleRelease --no-daemon

# 3. 产物路径
# app/build/outputs/apk/release/app-release.apk
```

**签名升级提醒**：Android 只认可同一签名证书的覆盖升级。自签名证书务必备份；如果丢失，只能卸载旧版再装新版，笔记因保存在云端账号不会丢失。若打算正式上架，请单独生成正式密钥并配置为 GitHub Secrets `ANDROID_KEYSTORE_PASSWORD`，不要用 CI 默认临时密码。

## 四、如果改用 uni-app 原生打包，需要注册 DCloud

当前 `apps/miniprogram/src/manifest.json` 的 `appid` 为空，走 DCloud 云打包需先完成：

1. 注册 **DCloud 账号**：打开 `https://dev.dcloud.net.cn/` → 注册 → 完成实名认证（个人身份证或企业营业执照）。
2. 申请 **AppID**：登录 DCloud 开发者中心 → 应用管理 → 新建应用 → 填写应用名称「VaultFlow · 墨流」→ 获得 AppID。
3. 把 AppID 填入 `apps/miniprogram/src/manifest.json` 的 `appid` 字段，同时确认 `app-plus.distribute.android.packagename` 为 `com.vaultflow.mobile`。
4. 生成 Android 签名证书（`.keystore`，同一证书用于后续所有版本升级），在 HBuilderX「发行 → 原生 App 云打包」中上传证书并打包 APK。
5. 云打包产物下载后即可安装。DCloud 也提供「离线打包」需自行安装 Android SDK，可避免云打包排队。

> 我们已提供独立的 `apps/android` 壳工程，因此**不必注册 DCloud 也能拿到 APK**；上述流程仅在你希望使用 uni-app 原生 App 运行时才需要。

## 五、上架国内应用市场需要注册与准备什么

若要把 APK 发布到应用商店，按下面顺序准备：

1. **域名与备案**：APK 内访问 `vaultflow.shmilylyp.cn`，该域名需完成 **ICP 备案**，且备案主体与后续 App 备案、开发者账号主体一致（个人或个人，企业或企业，不能混用）。
2. **工信部 App 备案**：在工信部「互联网信息服务备案管理系统」或托管商（腾讯云等）提交 App 备案，需提供包名 `com.vaultflow.mobile`、证书 SHA-256、域名 ICP 备案号、负责人核验。一般 1～20 个工作日。
3. **软件著作权**：向中国版权保护中心申请「计算机软件著作权登记证书」，需提交源代码与操作说明。可自行线上申请（免费，通常 30 个工作日左右），也可委托代办（付费、更快）。华为/小米/应用宝等多数市场要求提供。
4. **各应用市场开发者账号**（按要上架的市场分别注册）：
   - 华为应用市场：`https://developer.huawei.com/`（个人/企业实名，企业需营业执照）
   - 小米应用商店：`https://dev.mi.com/`（个人实名或企业资质）
   - OPPO / vivo 开放平台、腾讯应用宝：同样需实名或营业执照
   - 个人开发者通常不能上架新闻、医疗、金融等类目；笔记工具类一般可以个人主体上架。
5. **隐私合规材料**：官网已有[隐私政策](PRIVACY.md)与[用户服务协议](TERMS.md)，上架时需填写《隐私政策》URL、权限用途说明（相机/麦克风仅用于拍照识图与录音转文字）、ICP 备案号与 App 备案号。
6. **正式签名证书**：上架后所有后续版本必须使用同一份 keystore 签名，建议单独生成并离线保存，不提交到公开仓库。

完整顺序建议：**ICP 备案（已有）→ 申请软著 → 工信部 App 备案 → 注册各市场开发者账号 → 上传正式签名 APK 与合规材料 → 审核发布**。

## 六、常见问题

- **安装时提示「应用未安装 / 解析包错误」？** 多为下载不完整或系统版本过低。本 APK 要求 Android 7.0（API 24）及以上，请重新下载完整文件后再安装。
- **打开显示「暂时无法连接」？** APK 需要联网加载云端版，请检查网络后点「重新加载」；本地离线写作请使用电脑本地版。
- **APK 和网页版是同一套笔记吗？** 是。APK 加载的就是官网的云端版，登录同一邮箱账号即可看到相同笔记。
- **为什么安装时会提示风险/未知来源？** 因未经过应用市场审核且使用自签名证书，Android 会提示「未知来源应用」，属于正常现象；允许安装后即可正常使用。上架应用市场并接入正规签名后提示会减少。
