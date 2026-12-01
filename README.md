# 积木音乐 · Jimu Music

积木音乐是一款支持 Android 10 及以上的开源离线音乐播放器。你可以在同一张歌单里为每首歌单独设置重复播放次数。比如只想让第二首播放两遍，把它旁边的数字点到 2，播放器就会在第二遍结束后自动切到第三首。

Jimu Music is an offline Android music player with per-song repeat counts in playlists. To repeat a song a set number of times, tap the number next to it. Set the second track to 2 and the player plays tracks **1 → 2 → 2 → 3 → 4**, including when the screen is locked. Each playlist remembers its own counts.

## 歌单播放

1. 首次打开时允许读取音乐，完成扫描。在「音乐库」的「歌单」中创建歌单并添加歌曲，也可以导入 M3U。
2. 打开歌单，点歌名左侧的数字。初始为 1，每次点击加 1。右侧的重置箭头把这首歌恢复为 1 遍。
3. 点歌单上方的播放按钮，从第一首按顺序播放。也可以点一首歌直接从那里开始。正在重复的歌曲会显示当前遍数。

例如，四首歌的数字为 **1、2、1、1** 时，顺序是 **第 1 首 → 第 2 首 → 第 2 首 → 第 3 首 → 第 4 首**。遍数按歌单和歌曲保存。同一首歌可以在不同歌单中设置不同遍数，重新打开应用后继续有效。

锁屏和后台播放遵循相同的设置。手动切到下一首会跳过当前歌曲剩余的遍数。随机播放时，同一首歌的几遍会连续播放。主动选择单曲循环时优先遵循单曲循环。

[查看歌单界面](docs/playlist-play-counts.png)

## 安装与构建

在 Android 手机上下载签名 APK，点开安装。如果系统询问安装权限，在提示页允许当前文件管理器安装应用即可。发布版包名是 `app.jimumusic.player`，可以和上游播放器同时安装。[下载积木音乐 APK / Download APK](https://github.com/maodlife/jimu-music/releases/latest)

Android 10 首次启动时请允许读取本地音乐。播放、创建歌单和设置遍数只需要读取权限。编辑歌曲文件或删除手机上的音频时，应用会另行请求写入权限。

从源码构建需要 JDK 21、Android SDK Platform 37 和 Build Tools 36.0.0。设置 `ANDROID_HOME` 后，在项目根目录运行以下命令即可生成通用调试 APK 和执行单元测试。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest -Ppixelplayer.enableAbiSplits=false
```

设备测试使用 `./gradlew :app:connectedDebugAndroidTest`。构建供自行签名的通用发布 APK 可运行 `./gradlew :app:assembleRelease -Ppixelplayer.enableAbiSplits=false -Ppixelplayer.disableReleaseSigning=true`。

## 来源

积木音乐基于 PixelPlayerOSS v0.4.0。2026-11-30 至 2026-12-01，本项目新增了歌单逐曲播放遍数和重置功能，适配了 Android 10，并采用独立的包名和图标。曲库、播放队列、收藏、歌词、均衡器、睡眠定时和自托管音乐库等功能沿用上游实现。积木音乐修改版源码按 `GPL-3.0-or-later` 发布。[上游版本](https://github.com/PixelPlayerHQ/PixelPlayerOSS/tree/v0.4.0) · [本项目许可证](LICENSE)

## License

PixelPlayerOSS is licensed under the [GNU General Public License v3.0](LICENSE) (`SPDX-License-Identifier: GPL-3.0-or-later`).

```
PixelPlayerOSS
Copyright (C) 2026 Theo Vilardo

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
```

Distributed APKs include third-party components under their own licenses. In particular, the optional FFmpeg decoder dependency `org.jellyfin.media3:media3-ffmpeg-decoder` is GPL-3.0; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

<p align="center">
  PixelPlayerOSS upstream maintainer: <a href="https://github.com/lostf1sh">lostf1sh</a>
</p>
<p align="center">
  Original PixelPlayerOSS logo by <a href="https://github.com/NPSummers">Aureal</a>.
</p>
