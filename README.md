# Poohu

第三方虎扑安卓客户端（学习自用）。

## 现状

- 原生 Kotlin + Jetpack Compose（Material 3），单模块 `:app`
- 三个一级页面：**首页**（信息流 + 分类筛选 + 下拉刷新，演示数据）、**比赛**（**虎扑真实赛程**：NBA / CBA / 英超 / 世界杯等，按状态和日期分组 + 球类与赛事二级筛选（篮球下可选 NBA / CBA，足球下可选英超等，赛事选项按当前有数据的联赛动态生成）+ 悬浮胶囊底部导航 + 右下角「今天」定位按钮 + 下拉刷新；接口不可用时自动回退演示数据并提示）、**我的**（虎扑登录状态卡片 + 菜单；不再展示假用户资料）
- **比赛详情与社区讨论（原生页面）**：点击已结束比赛进入原生评分树，按球员展示头像、技术统计、场均评分与评论数；点击球员进入评分详情，可查看分数分布、**打分（2/4/6/8/10）**、**热评与最新评论分页**、**展开/加载楼中楼回复**、**点赞/取消点赞**、**发布评论**、**回复评论**；所有写操作需要虎扑登录态
- **登录虎扑**（我的 → 登录虎扑，二级路由）：内嵌虎扑官方 passport 登录页（WebView，只允许 hupu.com / hoopchina.com.cn 的 https 页面），登录成功后自动检测 `ua` Cookie，用 AndroidKeyStore 的 AES/GCM 加密后保存在本机；可在我的页退出登录并清除 Cookie
- **设置页**（我的 → 设置，二级路由）：主题模式（跟随系统/浅色/深色）、列表是否显示帖子摘要、清除缓存、关于
- **关于页**（二级路由）：品牌信息、版本号、开源地址、更新日志入口、开源许可（GPL-3.0）、参考项目、声明，以及**检查更新**（请求 GitHub Releases 公开接口，对比版本号，有新版弹窗提示并可跳转浏览器下载 APK，已是最新/失败有对应提示）
- 设置通过 DataStore Preferences 持久化：主题切换即时生效（含状态栏图标颜色），摘要开关实时作用于首页卡片
- 登录和赛程接口依赖 `INTERNET` 权限（同时用于检查更新访问 GitHub Releases）
- 首页与赛程兜底仍使用 `data/fake/` 下的假 Repository；比赛页已接入虎扑公开赛程接口 `match-api.hupu.com`，比赛详情 / 评分 / 评论已接入虎扑评分树与社区接口；首页信息流与个人资料接口尚未接入

## 目录结构

```
app/src/main/java/com/poohu/app/
├── PoohuApplication.kt        # Application，持有 AppContainer 并预读登录态
├── MainActivity.kt            # 单 Activity，edge-to-edge
├── di/AppContainer.kt         # 手写依赖容器（接口 → 实现）
├── data/
│   ├── model/                 # Post / Match / UserProfile
│   ├── repository/            # 仓库接口（上层只依赖接口）
│   ├── settings/              # AppSettings / ThemeMode + DataStore 实现
│   ├── update/                # AppUpdate + 版本号比较器
│   ├── hupu/                  # HupuUrls / HupuCookieSession / SecureCookieStore / HupuScheduleParser / HupuCommunityRepository（评分与评论）
│   ├── remote/                # HupuMatchRepository（真实赛程）、GitHubUpdateRepository（检查更新）
│   └── fake/                  # 假数据实现 + 示例数据（首页、赛程兜底）
└── ui/
    ├── PoohuApp.kt            # Scaffold + 底部导航 + NavHost
    ├── navigation/            # 路由定义
    ├── theme/                 # 配色（虎扑红）、字体
    ├── components/            # 通用组件（头像、Chip、加载/空状态）
    ├── util/                  # 计数格式化、外部链接
    ├── home/                  # 首页：Screen + ViewModel + UiState
    ├── games/                 # 比赛：Screen + ViewModel + UiState
    ├── matchdetail/           # 比赛评分树、球员评分详情、评论/回复/点赞
    ├── profile/               # 我的：Screen + ViewModel + UiState（含登录状态）
    ├── login/                 # 登录虎扑：WebView + Cookie 捕获
    ├── settings/              # 设置：Screen + ViewModel + UiState
    └── about/                 # 关于：Screen + ViewModel + 检查更新
```

## 构建

```powershell
.\gradlew.bat :app:assembleDebug
```

产物在 `app\build\outputs\apk\debug\app-debug.apk`。

## 接入真实数据说明

1. **赛程**：`data/remote/HupuMatchRepository.kt` 调用虎扑公开只读接口 `getScheduleListByTagForH5`（NBA / CBA / 英超 / 世界杯 + 公共热点按关键字过滤），解析逻辑在 `data/hupu/HupuScheduleParser.kt`，展示接口返回的全部场次；若全部来源失败，`GamesViewModel` 回退 `FakeMatchRepository` 并展示演示数据提示条
2. **登录**：走虎扑官方 passport 网页，`HupuCookieSession` 从 WebView 的 CookieManager 合并 6 个虎扑域名的 Cookie，检测 `ua` 后加密保存；登录后用于打分、发评论、回复、点赞/取消点赞等写接口
3. **评分与社区讨论**：`data/hupu/HupuCommunityRepository.kt` 调用虎扑评分树、热评、评论分页、楼中楼回复接口（只读接口可匿名访问），以及打分、发评论、回复、点赞/取消点赞写接口（需登录 Cookie）
4. `INTERNET` 权限已申请，无需再加

ViewModel 和 UI 层通过 `MatchRepository` / `HupuCookieSession` 解耦，替换数据实现时无需改动界面。

## 许可与致谢

- Poohu 原创代码基于 **GPL-3.0** 许可开源（见 [LICENSE](LICENSE)）。
- 登录（passport WebView + Cookie 会话 + AndroidKeyStore 加密存储）、赛程（虎扑公开赛程接口、频道合并与公共热点过滤）以及评分/评论接口与数据解析的实现思路参考了 [Miaopu / 喵扑](https://github.com/KiritoXDone/Miaopu)（GPL-3.0），代码为独立编写。