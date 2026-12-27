# GitHub 自动合并、编译与发版

工作流文件：`.github/workflows/build-release.yml`

目标仓库：`https://github.com/Baby0721/aerial-pro`（默认分支 `main`，历史已包含上游
`pengchujin/aerial-tv` 的官方提交，因此 CI 直接 `git merge` 上游 tag 即可，无需重建
merge base，也不需要 `--allow-unrelated-histories`）。

## 它做什么

1. **定时检查上游**（每天 02:17 UTC）：读取 `pengchujin/aerial-tv` 最新 tag，与本仓库
   最新 Release 比较；有新版本才进入构建。
2. **合并上游**：`git fetch upstream --tags` 后 `git merge <tag>`。
   - 合并成功：继续编译。
   - 出现冲突：**立即 `git merge --abort`，绝不强制覆盖或丢弃本地定制**，并在本仓库
     开一个 `merge-conflict` issue 列出冲突文件、给出人工解决步骤，然后让本次运行失败。
3. **解码翻页时钟素材**：`tools/flip-clock-digits.png.b64`（纯文本，可入库）在编译前
   `base64 -d` 还原为 `app/src/main/assets/flip-clock-digits.png`。该 PNG 本身在
   `.gitignore` 中，不提交二进制。
4. **签名**：从 Secrets 还原 `local/aerial-release.jks` 与 `local/signing.properties`。
5. **编译两个 flavor**（低内存参数，单 worker、关闭 daemon、Kotlin 进程内编译）：
   `standard` 与 `guard`，产物重命名为
   `aerial-standard.apk`、`aerial-guard.apk`。
6. **生成更新文件**：`tools/make-update-files.py` 从 `app/build.gradle.kts` 读
   `versionName`，合并上游 Release 说明与本地定制说明，产出：
   - `version.txt`：纯版本号，**无末尾换行**（末尾换行可能让最后一段被解析成 0，
     导致版本比较失败）；
   - `notes.json`：`{"releases":[{"v":"x.y","zh":[...],"en":[...]}]}`。
7. **发布 GitHub Release**：附带 4 个资产
   `aerial-standard.apk`、`aerial-guard.apk`、`version.txt`、`notes.json`。
8. **同步 `updates` 分支**：把 `version.txt`、`notes.json` 强制提交到 `updates` 分支，
   供 jsDelivr 读取；并尽力刷新 jsDelivr 缓存。该步失败不影响 Release 资产。

触发方式：

- **推送 `v*` 标签**（如 `v2.37`）：编译当前检出代码并发版（不合并上游）。
- **手动 Run workflow**：可填 `upstream_tag`（要合并的上游 tag）、`tag`（发布标签）、
  `notes`（本次说明）、`push_merge`（是否把合并提交推回 `main`，默认关闭）。
- **定时**：自动检测并合并最新上游 tag。

> `push_merge` 默认关闭：合并结果只用于本次构建和 Release，不会自动改写 `main`。
> 确认合并无误后，可在手动运行时勾选，或在本地解决冲突后自行推送。

## 一次性配置（必须做）

### 1. 提交本次定制文件

仓库已有完整官方历史，**不需要 `git init` 或重建历史**。把本次改动的文本文件推到
`main` 即可（二进制 PNG 不入库，见上）。完整清单见交付说明中的“待推送文件清单”。

`local/` 已在 `.gitignore`，keystore、密码、`signing.properties` 都不会被提交。

### 2. 配置签名 Secrets

仓库页面 → Settings → Secrets and variables → Actions → New repository secret，
添加以下 4 个：

| Secret 名 | 值 |
|---|---|
| `KEYSTORE_BASE64` | `base64 -w0 local/aerial-release.jks` 的一行输出（见下） |
| `KEYSTORE_PASSWORD` | 密钥库密码（`woaini`） |
| `KEY_ALIAS` | `aerial` |
| `KEY_PASSWORD` | 密钥密码（`woaini`） |

在本机生成 `KEYSTORE_BASE64`（注意 `-w0` 保证只有一行、无换行）：

```bash
cd aerial-tv-main
base64 -w0 local/aerial-release.jks
```

没有配置这些 Secret 时，工作流会回退到 debug 签名：只能全新安装，无法覆盖升级。

### 3. 触发构建

- 手动：Actions → Build and release → Run workflow。
- 发版：`git tag v2.37 && git push origin v2.37`。
- 定时：无需操作，每天自动检查上游。

首次运行建议手动触发一次（可留空 `upstream_tag`，直接构建当前代码），确认签名、
PNG 解码、Release 资产与 `updates` 分支都正常。

## 应用内自动更新的多源回退

更新逻辑在
`app/src/main/java/app/orchard/tv/update/Updates.kt`，`ControlCenter.kt` 的扫码升级页
也使用同一 Release 地址。

**版本与说明（`version.txt` / `notes.json`）依次尝试：**

1. `https://github.com/Baby0721/aerial-pro/releases/latest/download/<file>`
2. `https://cdn.jsdelivr.net/gh/Baby0721/aerial-pro@updates/<file>`

**APK（`aerial-standard.apk` / `aerial-guard.apk`）依次尝试：**

1. `https://github.com/Baby0721/aerial-pro/releases/latest/download/aerial-<flavor>.apk`
2. `https://ghproxy.net/<上面的 GitHub URL>`
3. `https://gh-proxy.com/<上面的 GitHub URL>`

`aerial.qust.me` 已移除：官方 APK 的包名/签名与本改版不同，安装校验会拒绝；且官方
版本可能比本改版更新，造成“提示有更新却装不上”的误判。

读取到的文本会在客户端统一 `trim()`，避免 CDN/代理追加空白导致版本号末段解析失败。

## 安装与升级注意

- **首次必须手动安装一次**包含新更新源的 APK（即本次构建出的包）。旧版本仍指向
  官方地址，无法自行切换到新源。
- 之后同签名版本可在应用内直接 OTA 升级；签名不一致时系统会拒绝覆盖安装，需要先
  卸载旧版再安装。
- 国内网络下 GitHub 直连失败时，版本/说明自动回退 jsDelivr，APK 自动回退 ghproxy
  镜像；若镜像也不可达，可手动打开 Release 页面下载。
