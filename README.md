# Poohu

第三方虎扑安卓客户端（学习自用，当前为假数据框架）。

## 现状

- 原生 Kotlin + Jetpack Compose（Material 3），单模块 `:app`
- 三个一级页面：**首页**（信息流 + 分类筛选 + 下拉刷新）、**比赛**（按状态/日期分组的赛程 + 球类筛选）、**我的**（资料卡 + 数据统计 + 菜单）
- **设置页**（我的 → 设置，二级路由，进入后隐藏底部导航）：主题模式（跟随系统/浅色/深色）、列表是否显示帖子摘要、清除缓存（显示占用并真实清理）、关于（版本号、开源地址、数据来源）
- **关于页**（我的 → 关于 Poohu，或 设置 → 关于 Poohu，二级路由）：品牌信息、版本号、开源地址、更新日志入口、声明，以及**检查更新**（请求 GitHub Releases 公开接口，对比版本号，有新版弹窗提示并可跳转浏览器下载 APK，已是最新/失败有对应提示）
- 设置通过 DataStore Preferences 持久化：主题切换即时生效（含状态栏图标颜色），摘要开关实时作用于首页卡片
- 三个业务板块的数据全部来自 `data/fake/` 下的三个假 Repository（模拟 350ms 延迟）；`INTERNET` 权限仅用于「检查更新」访问 GitHub Releases 公开接口

## 目录结构

```
app/src/main/java/com/poohu/app/
├── PoohuApplication.kt        # Application，持有 AppContainer
├── MainActivity.kt            # 单 Activity，edge-to-edge
├── di/AppContainer.kt         # 手写依赖容器（接口 → Fake 实现）
├── data/
│   ├── model/                 # Post / Match / UserProfile
│   ├── repository/            # 仓库接口（上层只依赖接口）
│   ├── settings/              # AppSettings / ThemeMode + DataStore 实现
│   ├── update/                # AppUpdate + 版本号比较器
│   ├── remote/                # GitHubUpdateRepository（检查更新，HttpURLConnection）
│   └── fake/                  # 假数据实现 + 示例数据
└── ui/
    ├── PoohuApp.kt            # Scaffold + 底部导航 + NavHost
    ├── navigation/            # 三个一级路由定义
    ├── theme/                 # 配色（虎扑红）、字体
    ├── components/            # 通用组件（头像、Chip、加载/空状态）
    ├── util/                  # 计数格式化
    ├── home/                  # 首页：Screen + ViewModel + UiState
    ├── games/                 # 比赛：Screen + ViewModel + UiState
    ├── profile/               # 我的：Screen + ViewModel + UiState
    ├── settings/              # 设置：Screen + ViewModel + UiState
    └── about/                 # 关于：Screen + ViewModel + 检查更新
```

## 构建

```powershell
.\gradlew.bat :app:assembleDebug
```

产物在 `app\build\outputs\apk\debug\app-debug.apk`。

## 接入真实数据时改哪里

1. 在 `data/remote/` 新增 Retrofit 接口 + DTO + `RemoteXxxRepository` 实现 `data/repository/` 里的接口
2. 在 `di/AppContainer.kt` 把 `FakeXxxRepository()` 换成 `RemoteXxxRepository(...)`
3. `INTERNET` 权限已为检查更新申请好，无需再加
4. 删除 `data/fake/` 下的假数据

ViewModel 和 UI 层不需要任何改动。