# 海贝标签助手（HiBy Tag Helper）

一个安卓本地工具：批量给手机里的音乐文件补全封面和 LRC 歌词，并直接写进音频文件标签，让信息跟着文件走，而不是依赖播放器的在线匹配。

## 功能

- 扫描本机音乐：MP3 / FLAC / WAV / M4A / M4B / AAC 等
- 网易云音乐 + QQ 音乐双源检索，失败时自动兜底
- 写入标签：MP3（ID3 APIC / USLT）、FLAC（Pictures / LYRICS）、M4A（covr / ©lyr）、WAV（ID3v2.4）
- WAV 额外生成同名 `.lrc` 和 `.jpg` 伴生文件，适配海贝音乐对 WAV 内嵌歌词支持有限的情况
- 自动去重、已写入单独列表、按格式分列表、默认不勾选
- 可选「深度覆盖旧封面」：清理目录级 cover / folder / front / album 图片

## 下载与安装

- 从 [Releases](https://github.com/cysx9903/hiby-tag-helper/releases) 下载最新 APK
- 包名：`com.lztz0001.hibytag`
- 版本：1.0-release（versionCode 2）
- 要求 Android 7.0（API 24）及以上
- 首次打开需要授权音乐所在目录的访问权限（SAF，不需要 root）
- 本版本已使用正式签名。安装过旧版（开发签名或旧包名 `com.example.hibytag`）的用户必须先卸载再安装，已写入音乐文件的标签不会丢失
- APK SHA-256：`16e7bfc4820e46e001e7230e54f04aeb172db642df4a375fea6a066399fd2c4c`

## 使用提示

1. 先选少量文件试写，确认封面和歌词效果。
2. 写入完成后重启播放器或重新扫描媒体库。
3. 旧封面仍存在时，一般是目录级封面图优先级更高，可开启「深度覆盖」；注意它会删除目录中的公共封面图。

## 隐私说明

- 音频文件只在本机读取和写入，不上传。
- 联网仅向音乐平台发送歌曲名、歌手等检索关键词，用于匹配封面和歌词。
- 匹配到的封面和歌词缓存在本机。

## 已知限制

- 仅支持 Android，不支持 iOS。
- 匹配依赖第三方音乐接口，冷门歌曲 / 翻唱 / 现场版可能匹配不到。
- WAV 的内嵌歌词在部分播放器上不生效，因此强制使用同名 `.lrc`。
- 当前版本为早期版本，建议先备份重要文件。

## 构建

本仓库包含 Android 工程源码，构建依赖：

- JDK 17
- Android SDK platform android-34、build-tools 34.0.0
- jaudiotagger 3.0.1（见 `THIRD_PARTY_NOTICES.md`）

工程源码位于 `app/`。构建链为 `aapt2 → javac → d8 → zipalign → apksigner`，详细命令见 `BUILD.md`。

## 反馈

提 Issue 时请附：机型、Android 版本、文件格式、复现步骤和截图 / 日志。

## License

本项目代码采用 MIT License，见 `LICENSE`。第三方依赖的许可证见 `THIRD_PARTY_NOTICES.md`。
