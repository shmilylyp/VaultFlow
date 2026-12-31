# VaultFlow 鸿蒙（HarmonyOS）HAP 打包指南

> 适用：纯血鸿蒙 HarmonyOS NEXT / 5.x。老版鸿蒙 4.x 及以下直接装 Android APK 即可。

## 原理

uni-app（JS 版）在鸿蒙上以「Web 渲染」运行：本仓库已经能把业务代码编译成鸿蒙可用的 Web 资源包
（`apps/miniprogram/dist/build/app-harmony`），最后一步由 **HBuilderX + DevEco Studio** 把资源包套进
ArkTS 工程壳并签名出 `.hap`。资源包内的 API 地址已按「非 http/https 协议 → 连官方云端」处理，
无需额外配置；仍支持应用内「设置服务地址」覆盖。

## 前置条件（一次性）

1. **HBuilderX 5.03+**（Windows 版即可）：https://www.dcloud.io/hbuilderx.html
   - 安装时勾选/之后在「工具-插件安装」里装「App-Android/iOS/鸿蒙 开发」插件。
2. **DevEco Studio 5.x**：https://developer.huawei.com/consumer/cn/deveco-studio/
   - 安装后按向导下载 HarmonyOS SDK（API 12+）。
3. **华为开发者账号**（个人实名即可）：https://developer.huawei.com/consumer/cn/ 登录 AGC。
4. Uni-app 编译器版本：本仓库已固定 `@dcloudio/uni-app-harmony@3.0.0-5030920261208003`，`pnpm i` 即可。

## 步骤一：编译资源包

```bash
cd apps/miniprogram
pnpm build:app-harmony
```

产物：`apps/miniprogram/dist/build/app-harmony/`（约 1.2MB）。
也可直接用预编译包 `dist/build/vaultflow-harmony-resources-1.4.2.zip`。

## 步骤二：HBuilderX 生成鸿蒙工程

1. HBuilderX → 文件 → 导入 → 从本地目录导入 **dist/build/app-harmony**（或 zip 解压后导入）。
2. 选中项目 → 工具栏「运行 → 运行到手机或模拟器 → **制作鸿蒙应用包**」（或「运行到鸿蒙」首次会自动生成
   HarmonyOS 工程壳，生成目录为项目旁 `app-harmony` 同级的原生工程）。
3. HBuilderX 会在生成的工程里自动带上 `manifest.json` 中 `app-harmony` 段的配置：
   - `bundleName: com.vaultflow.mobile`
   - 图标：`public/icons/icon-1024-maskable.png`（已生成）

## 步骤三：申请调试签名（华为 AGC）

1. AGC 控制台 → 我的项目 → 新建项目/应用，包名填 `com.vaultflow.mobile`（无需上架）。
2. 「HarmonyOS 应用 → 签名证书管理」：
   - 生成/关联调试设备 UDID（手机设置里查或 DevEco 自动收集）。
   - 申请 **调试证书 (.cer)** 与 **调试 Profile (.p7b)**。
3. DevEco Studio → File → Project Structure → Signing Configs → 勾选 Automatically generate
   signing files 也可自动完成（推荐，需登录华为账号）。

## 步骤四：构建并安装 HAP

1. DevEco Studio 打开 HBuilderX 生成的鸿蒙工程。
2. Build → Build Hap(s)/APP(s) → Build Hap(s)（Debug）。
3. 连接鸿蒙真机（开发者模式 + USB 调试）后 `Run`，或用 hdc 手动装：

```bash
hdc install entry/build/default/outputs/default/entry-default-signed.hap
```

4. 手机上首次启动若提示网络权限确认，允许即可。应用默认连接 `https://vaultflow.shmilylyp.cn`。

## 步骤五（可选）：正式分发

- 正式分发必须走华为应用市场：AGC 申请 **发布证书 + 发布 Profile**，DevEco 里 Build Release HAP，
  再按向导出 `.app` 包提交审核。
- 本项目 `app-harmony` 段预留了 `signingConfigs: {}` 占位；发布凭据一律走本机/CI 环境变量，不入库。

## 常见问题

| 现象 | 处理 |
| --- | --- |
| HBuilderX「运行到鸿蒙」菜单不存在 | 没装「App-Android/iOS/鸿蒙」插件，工具-插件安装里补装 |
| DevEco 报 hvigor/SDK 版本不匹配 | HBuilderX 生成的工程默认 API 12+；DevEco 里按提示升级 hvigorw 即可 |
| 装上后连不上后端 | 应用内「设置服务地址」或卸载重装（调试期 localStorage 被污染时） |
| 想改包名/图标 | `apps/miniprogram/src/manifest.json` 的 `app-harmony` 段，重跑步骤一 |

## 本地已验证 / 未验证边界

- ✅ 本机已验证：`pnpm build:app-harmony` 出资源包成功；云端地址回退逻辑编译进产物。
- ⛔ 本机无 DevEco/HBuilderX/华为签名，ArkTS 工程壳生成、签名、真机安装需按上述步骤在有工具链的环境完成。
