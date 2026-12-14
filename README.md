# rasaNG

An independent Android V2Ray/Xray client (forked from [2dust/v2rayNG](https://github.com/2dust/v2rayNG)), supporting [Xray core](https://github.com/XTLS/Xray-core) and [v2fly core](https://github.com/v2fly/v2ray-core).

[![API](https://img.shields.io/badge/API-24%2B-yellow.svg?style=flat)](https://developer.android.com/about/versions/lollipop)
[![GitHub commit activity](https://img.shields.io/github/commit-activity/m/rasa68/rasaNG)](https://github.com/rasa68/rasaNG/commits/master)
[![GitHub Releases](https://img.shields.io/github/downloads/rasa68/rasaNG/latest/total?logo=github)](https://github.com/rasa68/rasaNG/releases)

---

## Download / دانلود / 下载

Download the latest release here:

[https://github.com/rasa68/rasaNG/releases](https://github.com/rasa68/rasaNG/releases)

> [!NOTE]
> `rasaNG` uses its own independent package ID (`com.rasa.ng` / `com.rasa.ng.fdroid`), so it can be installed side-by-side alongside official `v2rayNG`.

---

### Geoip and Geosite

- geoip.dat and geosite.dat files are in `Android/data/com.rasa.ng/files/assets` (path may differ on some Android device)
- download feature will get enhanced version in this [repo](https://github.com/Loyalsoldier/v2ray-rules-dat) (note: it needs a working proxy)
- latest official [domain list](https://github.com/Loyalsoldier/v2ray-rules-dat) and [ip list](https://github.com/Loyalsoldier/geoip) can be imported manually
- possible to use a third-party dat file in the same folder, like [h2y](https://guide.v2fly.org/routing/sitedata.html#%E5%A4%96%E7%BD%AE%E7%9A%84%E5%9F%9F%E5%90%8D%E6%96%87%E4%BB%B6)

---

## Development guide / 开发指南

### Note

- Android project under the `V2rayNG` folder can be compiled directly in Android Studio, or using the Gradle wrapper.
- The aar can be compiled from [AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite).
- `rasaNG` can run on Android Emulators. For WSA, VPN permission needs to be granted via `appops set com.rasa.ng ACTIVATE_VPN allow`.
