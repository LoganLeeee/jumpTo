# jumpTo

安卓小工具：首次打开设置跳转目标，之后点桌面图标直接跳转，不显示任何界面、无延迟。
可选延时跳转（默认关闭，秒数可自定义，如 0.05 秒）：开启后先显示倒计时页
（大取消按钮），到时自动跳，点取消不跳。想重设只能清除缓存。

## 用法

1. 安装 `jumpTo.apk`（自签名，安装时需允许「安装未知应用」）。
2. 第一次打开 jumpTo，填跳转目标，点「保存并启用」：
   - 应用内链/深链：`https://maps.app.goo.gl/…`、`waze://?ll=-35.28,149.13&navigate=yes`、任意 `scheme://…`
   - `intent://…#Intent;…;end`
   - 网址：`https://…`，或直接填域名 `example.com/path`
   - 应用包名：`com.google.android.apps.maps`，或点「从已安装应用中选择」
   - `tel:`、`sms:`、`mailto:`、`geo:`、`market://` 等
   - 强制前缀：`pkg:com.example.app` 按应用打开，`url:example.com` 按链接打开
3. 建议先点「测试跳转（不保存）」确认能打开。保存时也会自动验证，
   跳不过去不会保存，避免锁死在坏目标上。
4. 保存后每次点 jumpTo 图标都直接跳到目标，不显示界面。
5. 首次跳转如果系统弹窗询问是否打开目标应用，选「一直允许」，
   以后就直接跳转、不再弹窗。

设置页是一页极简界面：输入框 + 选择应用/测试跳转 + 保存按钮 + 延时开关，
说明全部用图例（授权跳转选「一直允许」、清理缓存重设），
要点的地方统一标浅黄色小圆圈，不用文字描述。
语言默认跟随系统（中文系统显示中文，其余显示英文），
右上角地球图标可手动切换中/英文；明暗跟随系统暗黑/明亮模式自动切换
（Material 配色）。语言和延时设置也存在缓存里，清除缓存后全部恢复默认。
效果图见 `mockup.html` / `jumpTo-mockup.png`；广告位方案效果图见
`ads-mockup.html`（仅方案，未接入，当前版本无广告）。

## 重设

长按桌面 jumpTo 图标 → 点 ⓘ → 底部 **Clear data（清除数据）** → 选 **Clear cache（清除缓存）**，
下次打开就回到首次设置界面。
清除数据同样可以。

目标存在应用的缓存目录里，所以清理软件清缓存、或系统存储紧张自动清缓存时，
也会恢复到设置界面——这是「只能清缓存重设」的实现方式。

如果目标应用被卸载或链接失效，点图标只会提示
「目标打不开，请清除 jumpTo 缓存后重设」，不会自己回到设置界面。

## 隐私

不申请任何权限，没有联网权限，目标只存在本机缓存里，不上传。

## 重新打包

需要 JDK 17、Android SDK（platforms;android-36、build-tools;36.0.0）和 bundletool.jar，
SDK 默认找 `~/workspace/tools/android-sdk`，或设 `ANDROID_SDK_ROOT`。

```bash
./build.sh
```

产出 `jumpTo.apk`（直接安装）和 `jumpTo.aab`（Google Play 上架，
target API 36，符合 2026 年 Play 规范：全面屏、预测性返回、主题图标等）。
商店素材、文案、隐私政策和上架清单在 `play-store/` 目录。

签名 keystore 是 `jumpTo-release.keystore`（本地自签，上架时作为上传密钥）。
以后出新版覆盖安装/更新必须用同一个 keystore，不要外发、不要删、务必备份。
包名 `com.logan.jumpto`，最低 Android 8.0（API 26）。
