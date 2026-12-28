# 把 Aerial Pro 装到电视并设为主屏幕（给 Agent 的安装说明）

你在帮用户把 **Aerial Pro**（Aerial 的改版，开源桌面）装到 Android 电视上，并让它成为开机进入的桌面。
整个过程通过电脑上的 `adb` 完成，电视不需要 root。

**不要装官方版 Aerial。** 官方版包名是 `app.orchard.tv`，Aerial Pro 是 `app.orchard.tv.mod`，
签名不同、可以并存。装错了电视上会多出一个桌面，两个抢主页键。

---

## 0. 先确认前提

```bash
adb version                 # 没有 adb 先装：macOS brew install android-platform-tools / Windows 用 platform-tools 压缩包
adb connect <IP>:5555       # 电视需已开「开发者选项 → USB 调试 / ADB 调试」
adb devices                 # 必须看到 <IP>:5555  device；offline / unauthorized 先解决再往下
```

电视上打不开 ADB 时，让用户在电视里手动打开，不要用任何第三方「ADB 开启器」。

## 1. 下载

Release 里的文件名带版本号（`Aerial.Pro.v2.38.4.apk`），没有固定名的下载地址。先从 `version.txt` 取最新版本号，再拼 URL：

```bash
VER=$(curl -fsSL https://raw.githubusercontent.com/Baby0721/aerial-pro/updates/version.txt | tr -d '[:space:]')
curl -fsSLO "https://github.com/Baby0721/aerial-pro/releases/download/v${VER}/Aerial.Pro.v${VER}.apk"
```

固件拒绝安装「声明了桌面」的 App 时，改用守护版（文件名多 `-guard`）：

```bash
VER=$(curl -fsSL https://raw.githubusercontent.com/Baby0721/aerial-pro/updates/version.txt | tr -d '[:space:]')
curl -fsSLO "https://github.com/Baby0721/aerial-pro/releases/download/v${VER}/Aerial.Pro.v${VER}-guard.apk"
```

下载后当前目录会有 `Aerial.Pro.v<版本>.apk`（例如 `Aerial.Pro.v2.38.4.apk`）。不要从别处找 APK，也不要装应用商店、投屏、清理类工具。

## 2. 安装

```bash
adb install -r "Aerial.Pro.v${VER}.apk"
```

`VER` 是第 1 步设置的变量；如果是新开的终端，先重新执行第 1 步的 `VER=...` 赋值，或直接把文件名写全。

输出里有 `Success` 才算装好（部分固件失败也返回 0，只看输出文字）。

- `INSTALL_FAILED_UPDATE_INCOMPATIBLE` / `INSTALL_PARSE_FAILED_INCONSISTENT_CERTIFICATES`：
  电视上已经有一份别的签名的同包名版本。问过用户同意后 `adb uninstall app.orchard.tv.mod` 再装，
  卸载会丢设置、壁纸和照片。
- `INSTALL_FAILED_DUPLICATE_PERMISSION` / 固件禁止安装桌面类：换 `Aerial.Pro.v${VER}-guard.apk`（即第 1 步的守护版）。

## 3. 授权（不改这些，守护和屏保都不工作）

```bash
adb shell pm grant app.orchard.tv.mod android.permission.WRITE_SECURE_SETTINGS
adb shell pm grant app.orchard.tv.mod android.permission.ACCESS_FINE_LOCATION
adb shell appops set app.orchard.tv.mod SYSTEM_ALERT_WINDOW allow
adb shell appops set app.orchard.tv.mod WRITE_SETTINGS allow
adb shell appops set app.orchard.tv.mod REQUEST_INSTALL_PACKAGES allow
adb shell appops set app.orchard.tv.mod GET_USAGE_STATS allow
adb shell appops set app.orchard.tv.mod android:get_usage_stats allow
adb shell appops set app.orchard.tv.mod ACCESS_RESTRICTED_SETTINGS allow
```

每条都可能报「不支持」，报错就跳过继续下一条，不要中断。

## 4. 设为默认桌面（开机进入）

```bash
adb shell cmd package set-home-activity app.orchard.tv.mod/.MainActivity
```

命令不存在（Android 5/6）时用：

```bash
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
```

然后在电视上用遥控器选 Aerial Pro，勾「总是」。

## 5. 守护（让主页键回到 Aerial Pro）

标准版自带 Home Guard，装完即生效。小米电视待机后会把它关掉，重新打开：

```bash
adb shell settings get secure enabled_accessibility_services
```

把 `app.orchard.tv.mod/app.orchard.tv.mod.guard.HomeGuardService` 追加进去（原有内容不要删）：

```bash
adb shell settings put secure enabled_accessibility_services app.orchard.tv.mod/app.orchard.tv.mod.guard.HomeGuardService
adb shell settings put secure accessibility_enabled 1
```

## 6. 保持 ADB 常开（小米 / 红米电视）

用户要求保持 ADB 时，在电视的开发者选项里勾上「USB 调试」后再做一次
`adb tcpip 5555`，并确认重启后仍能连上。小米固件会自己关 ADB，属于已知行为，不要为此刷机。

## 7. 验收（把这几条命令的原始输出贴给用户）

```bash
adb shell dumpsys package app.orchard.tv.mod | grep -E "versionName|versionCode"
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT
adb shell settings get secure enabled_accessibility_services
adb shell dumpsys accessibility | grep -i "app.orchard.tv.mod" | head -5
```

判定标准：

- 第一行版本号与本次发布的版本一致；
- `resolve-activity` 返回 `app.orchard.tv.mod/.MainActivity`；
- 无障碍服务列表里有 `app.orchard.tv.mod/...HomeGuardService`；
- 电视上按主页键回到 Aerial Pro，不再回到原桌面。

## 8. 更新

以后有新版本，应用内会自动提示（控制中心 → 有新版本 → 下载并安装）。也可以重复第 1、2 步覆盖安装，
同一签名会保留 App、排列顺序、壁纸和设置。
