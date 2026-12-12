# 掘金任务监控（Android）

用 Android Studio 打开本文件夹 → 连接手机 → Run（或 Build > Build APK）。

1. 点「添加账号」，网页里登录 → 顶部填备注名 → 点「登录完成，保存」。可重复添加多个账号，每个账号 cookie 独立保存。账号列表勾选=参与监控，长按删除。
2. 填刷新间隔（秒，最少 10），点「开始后台监控」，允许通知并允许"忽略电池优化"。
3. 列表显示每个任务剩余条数；勾选要提醒的任务。某任务从 0 变成有数据时：高优先级通知 + 闹钟铃声 + 震动 + 熄屏亮屏。

后台/熄屏：前台服务 + PARTIAL_WAKE_LOCK。国产系统（小米/华为/OPPO/vivo）还需在系统设置里给本 App：自启动、后台无限制、锁屏后不清理。

数据来源：`https://juejin.baidu.com/juejin/indexin` 页面内嵌的 `window._smarty_page_data`，字段 `total_task_num`。
