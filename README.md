# 出门别忘 · Leave Home Reminder

一个开源 Android 离家提醒应用。设置家附近的提醒范围和日常事项，离开家时收到一条合并通知，减少出门后才想起遗漏物品的情况。

## 功能

- 设置或更新“家”的位置
- 添加、编辑和删除提醒事项，并为每项选择提醒日
- 调整离家范围和提醒等待时间
- 离家时收到当天事项的合并通知
- 在通知中标记已带、稍后提醒，或跳过当天
- 事项只保存在本机，不需要账号

## 开始使用

1. 使用 Android Studio 打开项目。
2. 等待 Gradle 同步完成，然后运行 `app`。
3. 在应用中设置家位置，并允许位置和通知权限。
4. 为了在应用关闭时检测离家，需要在系统设置中允许应用始终访问位置。

也可以在项目目录运行：

```powershell
.\gradlew.bat :app:assembleDebug
```

## 权限和提醒时效

离家检测通过 Google Play services 地理围栏完成。Android 后台地理围栏事件可能延迟数分钟，因此提醒时间不是精确闹钟；实际延迟也会受系统定位设置和设备省电策略影响。通知需要 Android 13 及以上的通知权限。

应用只在设备本地保存事项和家位置，不上传位置或提醒内容。

## 技术栈

- Kotlin
- Jetpack Compose / Material 3
- Google Play services Location

## 许可证

本项目以 MIT License 发布，详见 [LICENSE](LICENSE)。
