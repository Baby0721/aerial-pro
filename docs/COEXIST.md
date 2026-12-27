# 与官方 Aerial 共存（改包名）

改版与原版 Aerial 用不同的包名，装在同一台电视上互不影响：各有自己的数据目录、进程、
设置和默认桌面候选，卸载一个不会动另一个。

## 改了什么

| 位置 | 改动 | 为什么 |
|---|---|---|
| `app/build.gradle.kts` | `applicationId` = `app.orchard.tv.mod` | 包名不同，系统才当成两个 App |
| 同上 | `buildConfigField APP_ID` | 代码里不再硬写包名 |
| 同上 | `manifestPlaceholders["configAction"]` | ADB 广播名带包名，一条广播不会两边都收到 |
| `AndroidManifest.xml` | ConfigReceiver 的 action → `${configAction}` | 同上 |
| `res/xml/revival_account.xml`、`revival_sync.xml` | `accountType` → `app.orchard.tv.mod` | 账户类型必须唯一，否则两个 App 抢同一个系统账户 |
| `update/Updates.kt` | `PACKAGE` 常量 → `BuildConfig.APP_ID` | 否则自己更新时被判「非官方包」而拒绝安装 |
| `values/strings.xml`、`values-zh/strings.xml` | 应用名 → `Aerial Pro`（其余语言回退默认值） | 电视上两个图标不会同名 |

`namespace`（`app.orchard.tv`）没动：它只是源码包名和 R 类包名，不影响共存。

## 装法

```bash
adb install -r Aerial-flip-clock.apk          # standard：普通桌面版
adb install -r Aerial-flip-clock-guard.apk    # guard：不给声明 HOME 的机型用
```

两个 flavor 的包名相同，**只能装其中一个**。

改包名后官方版和改版互不覆盖：官方更新不会顶掉改版，改版也不会顶掉官方版。

## 需要注意的三件事

1. **两个都是桌面的情况**：standard 版声明了 HOME，官方版也声明了。系统里只有一个「默认
   桌面」，另一只要在系统设置里切换才会生效，不会两个同时抢。想真正并存使用，建议把改版
   设为默认桌面、官方版留在应用列表里。

2. **guard 版的桌面守护用无障碍服务**。两台（官方 guard + 改版 guard）同时开启会互相抢
   Home，只开一个。

3. **应用内更新只查改版自己的源**。`Updates.kt` 已不再请求 `aerial.qust.me`（官方包的包名/
   签名不同，校验会拒绝，且可能返回更旧的版本造成误判）。版本与更新说明依次从
   `github.com/Baby0721/aerial-pro/releases/latest/download/` 和 jsDelivr 的 `updates` 分支读取；
   APK 依次走 GitHub 直连、`ghproxy.net`、`gh-proxy.com` 镜像。详见 `docs/GITHUB_ACTIONS.md`。
   注意：首次安装的必须是已带这套更新源的 APK，之后才能在应用内 OTA 升级。

## 改包名时要一起改的地方

`app/build.gradle.kts` 里已有校验：`applicationId` 与两个 `revival_*.xml` 的
`android:accountType` 不一致时构建直接报错。改包名就改这三处（gradle 一处 + XML 两处）。

## ADB 指令的包名

原文档里的写法要换包名：

```bash
adb shell am broadcast -a app.orchard.tv.mod.CONFIG -n app.orchard.tv.mod/.guard.ConfigReceiver --ez check_update true
```

`tools/` 下的脚本（`tcast-push.py`、`install.sh`、`report.sh` 等）默认针对官方包名
`app.orchard.tv`，对改版使用时要传 `-p app.orchard.tv.mod` 或改脚本里的常量。
