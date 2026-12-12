<div align="center">
    <h1>IPTV直播</h1>
<div align="center">

![GitHub repo size](https://img.shields.io/github/repo-size/nbqcw123/mytv-android)
![GitHub Repo stars](https://img.shields.io/github/stars/nbqcw123/mytv-android)
![GitHub all releases](https://img.shields.io/github/downloads/nbqcw123/mytv-android/total)

</div>
    <p>使用 Android 原生开发的电视 / 平板直播软件</p>
    <p><b>特别说明：本项目为空壳播放器，本身不含任何频道，需投喂第三方直播源方可正常使用。</b></p>
    <p><b>v1.6.27</b></p>
    <p>本地增强版：DASH / 节目回看 / 自动刷新率 / 解码策略 / 卡死自愈 / 混合模式（网页直播自动全屏） / 局域网 WebUI 诊断面板；<b>单一安装包</b>，包内含 TV / Pad 两种显示模式，无单独的手机包 / Pad 包，在「设置 → 应用 → 显示模式」切换、重启生效（默认 TV）；Pad 与 TV 共用同一套界面，Pad 额外支持触摸（单击开菜单、左右切线路、上下切频道、单击确认），强制横屏，按分辨率自动适配；签名密钥由 GitHub Secrets 托管。变更记录见 CHANGELOG.md</p>
    <p>基于 <a href="https://github.com/yaoxieyoulei/mytv-android">yaoxieyoulei/mytv-android</a> 修改</p>
    <p>原始项目致谢：<a href="https://github.com/lizongying/my-tv">my-tv</a> · <a href="https://github.com/zhumeng11/IPTV">IPV6直播源</a> · <a href="https://github.com/fanmingming/live">live</a></p>

<img src="./screenshots/Screenshot_panel.png" width="96%"/>
<br/>
<img src="./screenshots/Screenshot_temp_panel.png" width="48%"/>
<img src="./screenshots/Screenshot_settings.png" width="48%"/>
</div>

## 使用

### 操作方式

> 遥控器操作方式与主流电视直播软件类似；

- 频道切换：使用上下方向键，或者数字键切换频道；屏幕上下滑动；
- 频道选择：OK 键；单击屏幕；
- 设置页面：按下菜单、帮助键，长按 OK 键；双击、长按屏幕；

### 触摸键位对应

- 方向键：屏幕上下左右滑动
- OK 键：点击屏幕
- 长按 OK 键：长按屏幕
- 菜单、帮助键：双击屏幕

## 功能说明

### 自定义直播源

- 设置入口：应用设置页 →「自定义直播源」，或局域网 WebUI
- 格式支持：m3u、tvbox
- 电视端「添加其他直播源」可直接输入地址提交，二维码与设置地址展示在输入框下方

### 多直播源（历史直播源）

- 打开应用设置界面，选中「自定义直播源」，弹出历史直播源列表
- 短按切换直播源，长按删除历史记录；功能类似「多仓」，用于快速切换源
- 获取成功自动加入历史，获取失败自动移出历史

### 直播源缓存时间

- 设置页弹出菜单选择：**2 小时 / 6 小时 / 12 小时 / 24 小时**，默认 24 小时

### 多线路

- 同一频道拥有多个播放地址，标识位于频道名称后方
- 左右方向键 / 屏幕左右滑动切换线路；当前线路播放失败自动尝试下一条
- 播放成功的线路域名加入「可播放域名列表」，下次优先匹配该列表中的线路

### 混合模式 / 网页直播

- 三档：**自动 / 开启 / 关闭**
- 自动：源线路全部失败后调用官方网页版兜底；开启：优先调用网页版；关闭：只用直播源
- 网页线路覆盖央视网、央视频、芒果TV、新蓝网、广东台、深圳广电等官方页面；加载后自动播放、自动全屏，返回键先退出全屏
- 芒果TV / 新蓝网线路支持按频道名自动选台；湖南地方频道、广东台部分频道及 CCTV-3/6/8 均有央视频或官网备用网页线路

### 自定义节目单

- 设置入口：应用设置页 →「自定义节目单」，或局域网 WebUI
- 格式支持：.xml、.xml.gz

### 读取直播源节目单（默认开启）

- 历史节目单弹窗首项开关，默认开启；开启后优先读取当前直播源 M3U 中的 `x-tvg-url`，切换直播源自动更新，无需手动改地址
- 直播源地址优先、自定义节目单靠后，两者可同时使用、互补（前一个失败自动尝试下一个）；两者都未配置时才回退默认源
- 关闭开关后只使用自定义节目单；WebUI 提供「跟随直播源 / 取消跟随」按钮

### 多节目单（历史节目单）

- 打开应用设置界面，选中「自定义节目单」，弹出历史节目单列表，短按切换、长按删除
- 历史列表「上名称、下地址」两行显示；直播源内嵌节目单为只读项，不会被误删

### 节目回看

- 设置页开启「节目回看」后，在节目单中选择已播节目，按 OK 进入回看，返回键回到直播
- 支持 default / append / shift / flussonic / xtream 五种 catchup 模板

### 当天节目单与频道收藏

- 当天节目单：选台界面选中频道后按菜单 / 帮助键或双击屏幕打开
- 频道收藏：选台界面选中频道后长按 OK 或长按屏幕；移动到频道列表顶部再按方向上键可切换收藏列表

## 播放能力

- HLS / DASH / RTSP / MP4，按频道配置硬解 / 软解策略，4K 绿屏规避
- 自动刷新率匹配（AFR）、AC3 / E-AC3 音频直通开关
- RTSP 无包自动回退 RTP-over-TCP，可强制 TCP；超时自动换源、断线重连
- 播放卡死先 seek 到直播边沿，仍无进度则自动换线路
- 画面比例：自动拉伸 / 16:9 / 4:3 / 原始，快捷面板与设置页均可选
- 播放器 UA 自定义（WebUI 预设：ExoPlayer / Chrome 电视 / Chrome 手机 / Safari）

## 局域网 WebUI

- 访问 `http://<设备IP>:10481`，网页依赖已本地化，无需外网 CDN
- **配置**：直播源、节目单、播放器 UA 分模块独立推送，互不影响；推送后电视端设置页即时显示，无需重启
- **诊断**：播放地址、协议 / 分辨率、帧率 / 视频解码器、音频 / 解码器、解码策略、自动刷新率；机型、运行时间、内存、缓存占用
- **配置管理**：上传本地 M3U 源、配置备份 / 恢复（JSON）
- **应用升级**：上传本地 APK，电视端更新安装
- **运行日志**：仅显示本次启动后的日志

## 直播源与节目单推荐

> 本项目是空壳播放器，本身不含任何频道与节目数据，需自行添加直播源（m3u / tvbox）。以下为 GitHub 上活跃维护的热门项目，地址均于 2026-12 实测可访问。仅用于技术学习与测试，请遵守当地法律法规。

### 直播源推荐

> 地址框右上角有复制图标，**点击即可一键复制**（GitHub 原生功能）。

1. **[suxuang/myIPTV](https://github.com/suxuang/myIPTV)** — 5.1k Star，央视 / 卫视较全，内置台标，自带 `x-tvg-url` 节目单

   ```
   https://raw.githubusercontent.com/suxuang/myIPTV/main/ipv4.m3u
   ```

2. **[Kimentanm/aptv](https://github.com/Kimentanm/aptv)** — 3k Star，APT V 官方源，自带节目单地址

   ```
   https://raw.githubusercontent.com/Kimentanm/aptv/master/m3u/iptv.m3u
   ```

3. **[Guovin/iptv-api](https://github.com/Guovin/iptv-api)** — 26k Star，自动采集测速，另有 `/ipv4/m3u`、`/ipv6/m3u` 接口

   ```
   https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/result.m3u
   ```

4. **[mzky/checklist](https://github.com/mzky/checklist)** — 聚合源，建议开启自动刷新

   ```
   https://raw.githubusercontent.com/mzky/checklist/master/itvlist.m3u
   ```

5. **[iptv-org/iptv](https://github.com/iptv-org/iptv)** — 146k Star，全球公开频道，可按国家 / 语言加载子集

   ```
   https://iptv-org.github.io/iptv/index.m3u
   ```

> **注意：运营商网络会显著影响实际播放**（同一源在电信 / 联通 / 移动 / 教育网表现不同，部分源需 IPv6 或内网环境）。上述地址只保证"能取到频道清单"，不代表每条频道都能播；**如遇卡顿、黑屏、无法播放，请更换其他直播源**。源站随时可能失效，请以各项目最新地址为准。

### 节目单（EPG）推荐

1. **[zhi35/iptv](https://github.com/zhi35/iptv)** — 528 Star，每日自动更新，央视 / 卫视 / 地方，gzip 省流量

   ```
   https://raw.githubusercontent.com/zhi35/iptv/master/epg.xml.gz
   ```

2. **zhi35/iptv（未压缩）** — 标准 XMLTV，兼容性更好

   ```
   https://raw.githubusercontent.com/zhi35/iptv/master/epg.xml
   ```

> 本应用「读取直播源节目单」默认开启：上述直播源多数已通过 `x-tvg-url` 内嵌节目单，添加直播源后节目单会自动跟随更新，一般**无需手动填写 EPG 地址**。仅当直播源不带节目单时，才需按「自定义节目单」单独添加上面的 EPG 地址。

## 下载与更新

- 从右侧 Releases 下载唯一的 APK（`mytv-android-*.apk`），或拉取代码本地编译
- **单一安装包**：包内含 TV / Pad 两种显示模式，默认进入 TV 界面；在「设置 → 应用 → 显示模式」中切换（TV / Pad），**重启应用后生效**；没有单独的手机包，手机界面目前为空壳占位、暂不可用
- 应用名称统一为「IPTV直播」，包名统一为 `top.yogiczy.mytv`；当前显示模式可在「设置 → 关于 → 显示模式」中查看
- **两种模式共用同一套 TV 界面**：Pad 模式在 TV 界面基础上支持触摸——单击画面弹出菜单、左右滑动切换线路、上下滑动切换频道、菜单内单击直接确认；遥控器操作与 TV 完全一致
- **Pad 模式仅适用于安卓 Pad（Android 平板）**，强制横屏；TV 模式适用于智能电视与电视盒子
- 老版本（v1.6.22 及之前）检查更新会下载同一个安装包，默认仍进 TV 界面，不会被换成别的版本
- 应用内「应用更新」点击即主动检查，多节点测速自动选最快下载点；弹窗显示本次更新内容与下载进度
- v1.5.9 起使用固定签名，同版本线可直接覆盖更新；从 v1.5.8 及更早版本升级需先卸载旧版再安装一次
- 架构：支持 ARM 32/64 与 x86_64，不支持 32 位 x86 平板

## 说明

- 主要解决 [my_tv](https://github.com/yaoxieyoulei/my_tv)（flutter）在低端设备上播放（4k）视频卡顿掉帧
- 仅支持 Android 5 及以上（Android 应用，含 TV / Pad 模式）
- 暂不支持 iOS / iPadOS
- 只在自家电视上测过，其他电视稳定性未知
- 画中画模式默认关闭，且多数电视盒子 ROM 对 TV 端 PiP 支持有限

## 功能清单

- [x] 换台反转、数字选台、超时自动关闭界面
- [x] 节目单、当天节目单、节目回看、节目进度
- [x] 开机自启、应用内更新
- [x] 多直播源、多线路、自定义直播源、直播源缓存时间
- [x] 多节目单、自定义节目单、直播源内嵌节目单自动跟随
- [x] 频道收藏、经典选台界面、界面缩放 / 字体缩放、时间显示
- [x] DASH / RTSP、自动刷新率、解码策略、音频直通、卡死自愈
- [x] 混合模式（央视网 / 央视频网页兜底）
- [x] 局域网 WebUI：配置推送、诊断面板、上传 APK / M3U、备份恢复、运行日志

## 赞赏

<div align="center">
  <img src="screenshots/reward_qrcode.jpg" width="240" alt="赞赏码" />

谢谢支持！你的鼓励是我前进的动力~

</div>
