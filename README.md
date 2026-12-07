<div align="center">

# 🎙 Next Voice

**Scroll with your voice. Say "next" — the next video appears.**

[English](#english) · [فارسی](#فارسی)

![version](https://img.shields.io/badge/version-0.8-6C4DFF) ![android](https://img.shields.io/badge/Android-8.0%2B-2D9CFF)

</div>

---

## English

Next Voice is a small Android app that listens for a voice command and swipes the screen for you. Say **"next"** and it swipes up (next Reel / Short / TikTok). Say **"previous"** and it swipes down.

### Features

- Hands-free next / previous in any app (Instagram Reels, YouTube Shorts, TikTok, X, …)
- Fully offline recognition after a one-time model download (Vosk)
- Persian and English commands
- **Only my voice** – enroll your voice so other people (or the video itself) can't trigger it
- Adjustable voice-match sensitivity
- Modern dark UI

### Install

Download an APK from the [Releases](../../releases) page or from the *Actions → NextVoice-APKs* artifact:

| File | For |
|---|---|
| `NextVoice-arm64-v8a-debug.apk` | Most modern phones |
| `NextVoice-armeabi-v7a-debug.apk` | Older 32-bit phones |
| `NextVoice-universal-debug.apk` | Any device (larger file) |

### How to use

1. Open the app and enable **Accessibility** (needed to perform the swipe).
2. Choose a language and download the voice model (~60 MB, once).
3. *(Optional)* Tap **Enroll my voice** and say the two commands 6 times in a quiet place.
4. Tap the big round button, open Instagram, and say **"next"**.

Keep the screen on, and exclude the app from battery optimization so Android doesn't stop it.

### Where it works

| App | Result |
|---|---|
| Instagram Reels, TikTok, YouTube Shorts | Next / previous video |
| Feeds (Instagram feed, X, Telegram) | Scrolls about half a screen |
| Regular YouTube videos | Scrolls the page only |

The app simulates a swipe from the middle of the screen, so behavior depends on the target app. Some apps (e.g. banking apps) block accessibility gestures.

### Build

```bash
gradle assembleDebug
```

Output APKs (arm64-v8a, armeabi-v7a, universal) are in `app/build/outputs/apk/debug/`.
A GitHub Actions workflow (`.github/workflows/build.yml`) builds them on every push.

### Notes

- Voice matching is approximate: speaker recognition on a single short word is not perfect. Tune the sensitivity slider.
- The Persian model is small, so accuracy varies by accent.
- Permissions: microphone (listening), Accessibility (swipe), foreground service (stay alive), internet (model download only).
- Nothing is recorded or uploaded; audio is processed on the device.

---

## فارسی

Next Voice یه برنامه‌ی اندرویدیه که به دستور صوتی گوش می‌ده و جای تو صفحه رو می‌کشه. بگو **«بعدی»** تا ویدیوی بعدی بیاد (ریلز، شورتس، تیک‌تاک) و بگو **«قبلی»** تا برگرده.

### امکانات

- بعدی و قبلی بدون دست، توی هر برنامه‌ای (ریلز اینستا، شورتس یوتیوب، تیک‌تاک، X و …)
- تشخیص کاملاً آفلاین بعد از یک بار دانلود مدل (Vosk)
- دستورهای فارسی و انگلیسی
- **فقط صدای من**: صدات رو ثبت کن تا صدای بقیه یا خود ویدیو چیزی رو عوض نکنه
- حساسیت قابل تنظیم برای تطبیق صدا
- رابط مدرن و تیره

### نصب

یکی از APKها رو از بخش [Releases](../../releases) یا خروجی *Actions → NextVoice-APKs* بگیر:

| فایل | برای |
|---|---|
| `NextVoice-arm64-v8a-debug.apk` | بیشتر گوشی‌های امروزی |
| `NextVoice-armeabi-v7a-debug.apk` | گوشی‌های قدیمی ۳۲ بیتی |
| `NextVoice-universal-debug.apk` | همه‌ی دستگاه‌ها (حجم بیشتر) |

### طرز استفاده

۱. برنامه رو باز کن و **Accessibility** رو فعال کن (برای کشیدن صفحه لازمه).
۲. زبان رو انتخاب کن و مدل صدا رو دانلود کن (حدود ۶۰ مگابایت، فقط یک بار).
۳. *(اختیاری)* «ثبت صدای من» رو بزن و توی یه جای ساکت ۶ بار دستورها رو بگو.
۴. دکمه‌ی گرد بزرگ رو بزن، برو اینستا و بگو **«بعدی»**.

صفحه باید روشن بمونه و برنامه رو از بهینه‌سازی باتری مستثنی کن تا اندروید نبندتش.

### روی چه برنامه‌هایی کار می‌کنه

| برنامه | نتیجه |
|---|---|
| ریلز اینستا، تیک‌تاک، شورتس یوتیوب | ویدیوی بعدی و قبلی |
| فیدها (فید اینستا، X، تلگرام) | حدود نصف صفحه اسکرول می‌شه |
| ویدیوی معمولی یوتیوب | فقط صفحه اسکرول می‌شه |

برنامه یه کشیدن از وسط صفحه شبیه‌سازی می‌کنه، پس نتیجه به برنامه‌ی مقصد بستگی داره. بعضی برنامه‌ها (مثل بانکی‌ها) حرکت‌های Accessibility رو بلاک می‌کنن.

### بیلد

```bash
gradle assembleDebug
```

APKها (arm64-v8a، armeabi-v7a و universal) توی `app/build/outputs/apk/debug/` ساخته می‌شن. ورک‌فلوی GitHub Actions هم با هر push اونها رو می‌سازه.

### نکته‌ها

- تطبیق صدا تقریبیه، چون تشخیص گوینده روی یه کلمه‌ی کوتاه کامل نیست. اسلایدر حساسیت رو تنظیم کن.
- مدل فارسی کوچکه و دقتش روی لهجه‌های مختلف فرق می‌کنه.
- مجوزها: میکروفون (گوش دادن)، Accessibility (کشیدن)، سرویس پیش‌زمینه (زنده موندن)، اینترنت (فقط دانلود مدل).
- هیچ صدایی ضبط یا آپلود نمی‌شه و پردازش روی خود گوشی انجام می‌شه.
