<p align="center">
  <img src="play-store/feature-graphic-1024x500.png" alt="jumpTo" width="720">
</p>

<h1 align="center">jumpTo</h1>

<p align="center">
  <b>Turn any app launch into a deep-link jump.</b><br>
  Set a target once — then tapping the icon, or any automation that opens
  jumpTo, goes straight to the exact page you want. No interface, no delay.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/permissions-none-blue" alt="No permissions">
  <img src="https://img.shields.io/badge/internet-not%20required-blue" alt="No internet">
  <img src="https://img.shields.io/badge/license-MIT-green" alt="MIT License">
</p>

---

## The problem

Android phones are great at **scene automation**: connect to your car's
Bluetooth, tap an NFC tag, arrive at a location, or start a routine — and
the system can react automatically.

But there is a catch. Most built-in automation tools (Modes & Routines,
scene/routine features, shortcut actions) can only **open an app**. They
cannot open a specific page inside an app, start navigation to a saved
place, or resume a particular playlist — because that requires a
**deep link**, and automation tools don't let you enter one.

## The idea

**jumpTo is the missing adapter.** It is a tiny app whose only job is to
jump:

1. You set a custom deep-link target once, inside jumpTo.
2. Your automation (or your finger) opens jumpTo, like any other app.
3. jumpTo instantly forwards to the deep link — no screen shown, no delay.

![How jumpTo works](docs/how-it-works.png)

### Example: get in the car, navigation starts

| Step | What happens |
| --- | --- |
| 🚗 Phone connects to car Bluetooth | Your routine/scene triggers |
| 🤖 Automation opens jumpTo | The only action the system needs to support |
| 🧭 jumpTo jumps to `waze://?ll=-35.28,149.13&navigate=yes` | Waze opens already navigating home |

The same trick works for music, maps, and anything else with a deep link:

| Scene | Deep-link target | Result |
| --- | --- | --- |
| 🚗 Car Bluetooth connects | `waze://?ll=<lat>,<lng>&navigate=yes` | Waze navigation starts |
| 🎵 Driving / workout routine | `spotify:playlist:<id>` | Your playlist opens |
| 📍 Arrive at a place | `https://maps.app.goo.gl/…` | Google Maps opens the place |
| 🏷️ NFC tag on your desk | Any app deep link | Straight to the page you need |
| 👆 Home-screen icon | Any target below | One tap, direct jump |

## Features

- **Instant jump** — after setup, opening jumpTo shows nothing and
  forwards immediately.
- **Any target** — app deep links (`scheme://…`), `intent://…` links,
  URLs and bare domains, package names, or pick from installed apps.
  `tel:`, `sms:`, `mailto:`, `geo:`, `market://` and friends work too.
- **Optional delay** — off by default. Set a custom delay (e.g. `0.05s`)
  to briefly show a countdown page with a big cancel button.
- **Picture instructions** — setup explains authorization and reset with
  diagrams, tap targets marked with a light-yellow dot.
- **System-friendly** — English/Chinese follows your system language
  (switchable in-app); light/dark mode follows your system.
- **Private by design** — no permissions, no internet, no ads, no
  analytics, no third-party SDKs. Your target is stored only in the
  app's local cache.

## Screenshots

<p align="center">
  <img src="play-store/screenshot-1.png" width="200" alt="Setup (light)">
  <img src="play-store/screenshot-2.png" width="200" alt="Setup (dark)">
  <img src="play-store/screenshot-3.png" width="200" alt="Setup (English)">
  <img src="play-store/screenshot-4.png" width="200" alt="Delay cancel page">
</p>

## Quick start

1. Install jumpTo and open it.
2. Paste your deep link / URL, or pick an installed app.
3. Tap **Test jump** to verify, then **Save & enable**.
   Saving validates the target first — a broken target is never saved.
4. If the system asks on first jump, choose **Always allow**.
5. Point your automation, routine, NFC tag, or home-screen icon at
   jumpTo. Done.

### Supported target formats

```text
https://maps.app.goo.gl/…                  Google Maps link
waze://?ll=-35.28,149.13&navigate=yes      Waze navigation
spotify:playlist:<id>                      Music deep link
https://example.com/page                   URL (bare domains work too)
com.google.android.apps.maps               Package name
pkg:com.example.app                        Force package handling
url:example.com                            Force link handling
intent://…#Intent;…;end                    Android intent URI
```

## Reset / change target

**Long-press the jumpTo icon → tap Settings** to return to the setup page
with your current target and delay pre-filled.

To reset completely, the target lives in the app cache:

**Long-press the jumpTo icon → tap ⓘ → Clear data → Clear cache**

Next launch returns to the setup page. (Clearing app data works too.
Note: cache-cleaner apps or system cache purging under storage pressure
will also reset jumpTo.)

If the target app is uninstalled or the link stops working, jumpTo shows
a short message telling you to clear its cache and set up again.

## Privacy

jumpTo collects nothing. It requests no permissions, has no internet
access, and stores your target, delay setting, and language choice only
in its local cache on your device. See the
[privacy policy](play-store/privacy-policy.md).

## Build from source

No Gradle — a small shell script drives the Android SDK build tools
directly. You need JDK 17 and the Android SDK
(`platforms;android-34`, `build-tools;34.0.0`; `SDK_VER=36` for the
Google Play target-API build, plus `bundletool.jar` for the AAB).

```bash
JUMPTO_KS_PASS=<your keystore password> ./build.sh
```

This produces `jumpTo.apk` (direct install) and `jumpTo.aab`
(Google Play). The signing keystore is **not** in this repository;
generate your own and keep it safe — updates must be signed with the
same key.

- Package: `com.logan.jumpto`
- Min SDK: 26 (Android 8.0)

## Google Play

Store assets, listing copy (EN/中文), privacy policy, and the submission
checklist live in [`play-store/`](play-store/).

## License

[MIT](LICENSE)

---

## 中文简介

jumpTo 是一个把「打开应用」变成「深层链接跳转」的小工具。

安卓系统的场景自动化（连上车载蓝牙、NFC、到达地点、例行程序等）
通常只能打开某个应用，没法直接进入应用内的具体页面。jumpTo 补上
这一环：先在 jumpTo 里设置好自定义深层链接（比如 Waze 导航、
音乐歌单、Google 地图地点），之后自动化只要打开 jumpTo，
就会立刻跳转到目标页面，不显示界面、没有延迟。

可选延时跳转（默认关闭，秒数可自定义，如 0.05 秒），延时页有
大大的取消按钮。中英文和明暗模式都跟随系统。零权限、不联网、
无广告，目标只存在本机缓存；长按图标点「设置」可回设置页修改；完全重设只需长按图标 → ⓘ →
Clear data → Clear cache。
