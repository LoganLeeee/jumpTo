# jumpTo 上架 Google Play 清单

## 已按规范完成（v1.3）

- [x] target API 36（Android 16）——2026-08-31 起 Play 新应用/更新的硬性要求
- [x] AAB 格式（Play 不再接受 APK 上架）：`jumpTo.aab`，已用上传密钥签名并通过 bundletool validate
- [x] APK 同步产出（`jumpTo.apk`）供直接安装测试，v2/v3 签名
- [x] 全面屏 edge-to-edge + 系统栏 insets 避让（target 35+ 要求）
- [x] 预测性返回手势（enableOnBackInvokedCallback + OnBackInvokedCallback）
- [x] 明暗模式跟随系统（Material 配色）
- [x] 自适应图标 + 单色主题图标（monochrome）
- [x] 触控目标 ≥48dp、无障碍 contentDescription
- [x] 零权限、零联网、无广告、无第三方 SDK（数据安全申报最简单档）
- [x] 16 KB 页大小：无原生库，天然兼容
- [x] 商店素材：512 图标、1024×500 宣传图、4 张 1080×1920 截图
- [x] 商店文案中英文（store-listing.md）、隐私政策稿（privacy-policy.md）

## Play Console 申报建议答案

- 数据安全 Data safety：不收集、不分享任何数据；无数据传输；用户可通过清缓存删除本机数据
- 广告 Ads：不含广告
- 应用访问 App access：全部功能无需登录、无特殊访问限制
- 内容分级 Content rating：工具类，无暴力/色情/赌博等内容，预计 Everyone
- 目标受众 Target audience：13 岁以上（不要选儿童，避免 Families 政策额外要求）
- 政府/金融/健康/新闻类申报：均否
- 隐私政策 URL：需把 privacy-policy.md 发布到一个公开网址后填入（见下）

## 还需要你本人完成的（我无法代办）

1. 注册 Google Play 开发者账号（一次性 US$25）并完成身份验证；
   个人账号需验证身份证件，组织账号需 D-U-N-S 编号。
2. 个人开发者账号（2023-11-13 后注册）上架前需先做封闭测试：
   至少 12 名测试者连续测试 14 天，才能申请正式发布权限。
3. 隐私政策已发布到 GitHub Pages：
   https://loganleeee.github.io/jumpTo/play-store/privacy-policy.html
   （联系邮箱已填）；Play Console 里也要填开发者联系邮箱。
4. 在 Play Console 创建应用，上传 `jumpTo.aab`，填文案、素材和上面的申报，
   提交审核。首次审核通常几天。
5. 启用 Play App Signing（默认）：当前 keystore 作为上传密钥，
   务必备份 `jumpTo-release.keystore`，丢失将无法更新应用。

## 以后接广告/付费时要补的

- 广告 SDK 会引入联网 + 广告 ID 权限，需更新数据安全申报、隐私政策，
  并在 Console 声明含广告；面向儿童的广告规则更严（本应用目标受众非儿童）。
- 付费（Pro 买断）需 Play 结算账号 + 税务/银行信息，
  数字商品必须走 Google Play Billing。
