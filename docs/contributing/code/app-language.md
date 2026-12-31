# 应用语言

应用提供英文、阿拉伯语、简体中文、繁体中文（香港、台湾）界面，默认语言是英文（`DefaultAppLocale`）。
可选语言列在 `SupportedLocales`。桌面端、iOS 和 Android TV 使用 `UISettings.appLanguage`，
其中 `null` 表示跟随系统。Android 手机端由下文的 `AppLocaleController` 管理。

## 字符串资源

字符串位于 `app-lang/src/androidMain/res/values*/`，`values` 是英文。阿拉伯语必须翻译每一条字符串并保留占位符，
由 `StringResourceParityTest` 检查。Bangumi 返回的标签、职位、角色类型是中文，显示时用 `renderSubjectTag`、
`renderPersonPosition` 等函数转换，查询和导航仍使用原文。没有译名的标签按原文显示。

## 自动翻译外部内容

标题、简介、评论、弹幕等来自网络的内容由 `ContentTranslationService` 翻译为界面语言。界面根组件通过
`LocalContentTranslator` 提供翻译器；为 `null` 时（中文界面、关闭设置、预览与测试）显示原文。

- 界面必须使用 `me.him188.ani.app.ui.foundation.text.Text`（Android TV 使用 `me.him188.ani.tv.ui.foundation.text.Text`），
  不要直接使用 Material 的 `Text`，`ContentTranslationTest` 会检查。带样式的 `AnnotatedString` 按原文显示，
  `RichText` 逐段翻译。需要显示原文的界面提供 `LocalContentTranslator provides null`。
- 译文只用于显示。搜索、数据源匹配、导航参数和缓存使用原文。
- 弹幕加载后由 `EpisodeViewModel` 提前翻译整集，尚未译好的弹幕显示原文。
- 默认后端是 Google 翻译的公开网页接口，不需要密钥，也没有服务保证。用户可以在设置中填写兼容 LibreTranslate 的服务器。
  请求失败后暂停请求一分钟，界面显示原文。
- 需要翻译的文本会发送给翻译服务，其中可能包含评论和用户昵称。

## 从右向左布局

阿拉伯语下 `AniApp` 按 `Locale.isRtl` 提供 `LayoutDirection.Rtl`。以下界面固定从左到右：

- 播放器（`VideoScaffold`）：时间轴、手势和左右键都以向右为前进。
- Android TV：焦点移动按遥控器的物理左右键编写。

## Android 手机端

Android 的语言设置由 `app-platform` 中的 `AppLocaleController` 管理，`null` 表示跟随系统。用户未选择时使用 `DefaultAppLocale`。
设置页通过 `createAppLocaleController(context)` 读取选择，并调用 `setLanguageTag(activity, tag)` 保存和应用。

- Android 13 及以上直接使用系统 `LocaleManager`。系统负责持久化、更新配置和重建 Activity。
- Android 12 及以下使用应用私有的 `app_locales` SharedPreferences，并在选择变化时重建 Activity。
  未设置偏好时兼容读取已发布版本的 AppCompat 语言存储。升级到 Android 13 时将私有偏好迁移到系统，
  系统已有的选择优先，迁移只执行一次。系统不区分“未选择”和“跟随系统”，因此默认语言只在首次运行时写入一次，
  由 `default_applied_to_system` 标记。
- Activity 必须在 `attachBaseContext` 中调用 `wrapBaseContext`，让 Android 12 及以下的资源配置包含所选语言。
  `AniComponentActivity` 提供该集成。自定义宿主也必须显式接入；控制器不要求 AppCompatActivity。
  配置覆盖只包含语言字段，其他配置由 Android 更新。跟随系统时不创建配置覆盖。
- 宿主在 `onCreate` 创建 UI 前及 `onConfigurationChanged` 中调用 `applyDefaultLocale`，
  让 Android 12 及以下的进程默认 Locale 与 Activity 资源一致。Compose Multiplatform 的字符串资源和
  使用默认 Locale 的格式化代码依赖该设置。

`application` 的 `AppLocaleControllerTest` 使用生产 Activity 基类和 Compose `stringResource`，
检查选择、资源配置和实际渲染文本在语言切换、Activity 重建和再次启动后保持一致。
应分别在 API 30 和 API 35 模拟器上运行，以覆盖应用持久化和系统持久化两条路径：

```shell
./gradlew :app:shared:application:connectedAndroidDeviceTest \
  -Pandroid.testInstrumentationRunnerArguments.class=me.him188.ani.app.platform.AppLocaleControllerTest
```
