# 中V音乐（安卓）

B站「中V圈」歌曲索引 + 播放器。Android WebView 壳 + Java 桥，单文件前端（assets/index.html）。

## 特点

- 内置 15 万+ 首曲库（assets/zv_index.db，含 中V / 泛中V / 日V 分类）
- 离线可用：播放、歌词走 B站/网易云公开接口；曲库、榜单、每日推荐都能本地算
- 内置爬虫：登录 B站 Cookie 后可在「设置 → 更新曲库 → 本地更新曲库」按歌姬扫最近新歌写回本地库（每天自动一次）
- 播放页：歌词（逐字/行级填充/自动换行）、PV、均衡器、倍速、光效
- 分类：歌姬 / 年份 / P主 / 殿堂曲(10万+) / 传说曲(100万+) / 神话曲(1000万+)，陪搜索、无限加载
- 收藏 / 历史 / 歌单 / 下载 / 每日推荐 / 新歌榜 / 周榜

## 构建

需要 android-sdk-build-tools(aapt2) + android-sdk-platform-23(android.jar) + openjdk + python3。

```
./build.sh          # 产出 build/zvmusic-vX.Y.apk（debug.keystore 签名，可覆盖安装）
```

改版本：AndroidManifest.xml 的 versionCode/versionName + build.sh 的 OUT + assets/index.html 里的 appVer/APP_VER。

## 目录

- `src/com/xiaoruan/zvmusic/MainActivity.java`：WebView、SQLite、播放、下载、登录、歌词、通知、小组件桥
- `assets/index.html`：全部 UI 与逻辑
- `assets/zv_index.db`：曲库（videos 表）
- `res/`、`AndroidManifest.xml`、`build.sh`、`debug.keystore`、`tools/r8.jar`

## 说明

默认 `DB_SRC = ""`（不依赖任何自建服务器）。想接自己的更新源，可把 DB_SRC 改成一个放了
`zv_index.db / update.json / delta.json / rank.json / daily.json` 的地址。
