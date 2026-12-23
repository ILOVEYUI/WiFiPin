<div align="center">
  <img src="docs/icon.svg" width="84" alt="WiFiPin">
  <h1>WiFiPin</h1>
  <a href="README.md">简体中文</a> · <strong>English</strong>
</div>

When several access points share a Wi-Fi name, your phone may roam to one farther away. WiFiPin lets Android remember a specific access point address (BSSID) for **the network you are currently using**. Pin the current connection, select another compatible access point with the same name, or restore automatic roaming.

**[Download the Android APK](https://github.com/ILOVEYUI/WiFiPin/releases/latest)** · [Illustrated PDF in Chinese](docs/WiFiPin-zh-CN.pdf) · [Download Shizuku](https://shizuku.rikka.app/download/)

<p align="center">
  <img src="docs/ui-en.png" width="30%" alt="WiFiPin · English">
  <img src="docs/ui-zh.png" width="30%" alt="WiFiPin · Simplified Chinese">
  <img src="docs/ui-tw.png" width="30%" alt="WiFiPin · Traditional Chinese">
</p>

## Language

Starting with 2.1.0, WiFiPin follows your phone’s language preferences by default. It supports English, Simplified Chinese and Traditional Chinese. If none of your preferred languages are supported, it uses English. Switching languages leaves network names, BSSIDs and saved Wi-Fi settings unchanged.

On Android 13 or later, search for **App languages** in Settings to choose a language just for WiFiPin. Select **System default** to follow the phone again. Settings labels may vary by manufacturer.

## Get started

WiFiPin runs on Android 11 or later. For updating saved networks, use **Shizuku 13.6.0**. Root access is optional. Your device must support setting a BSSID.

1. Install WiFiPin and connect to the network you want to manage in Android settings.
2. Follow the [official Shizuku guide](https://shizuku.rikka.app/guide/setup/) to pair through wireless debugging. Start Shizuku, return to WiFiPin and tap **Authorize Shizuku**.
3. Check the network name at the top. Tap **Refresh**. The first entry is your current connection. Select it, choose another access point with the same name and compatible security, or tap **Enter BSSID manually** to enter the full address.
4. Confirm the network and address. Tap **Pin current access point** or **Pin selected access point**. For a password-protected network, enter its Wi-Fi password. An incorrect password can prevent reconnection.
5. Once **Saved and verified** appears, switch Wi-Fi off and on. After reconnecting, refresh and check that both the **live address** at the top and **Saved pin** match the target.

> A matching Wi-Fi name alone does not identify a trusted access point. Verify the address before entering it manually. A pinned phone may lose connectivity when you leave the access point’s coverage area.

### Unpin, switch networks or recover

- **Restore roaming.** While connected to that network, select **Auto roaming**, tap **Restore auto roaming** and confirm. Reconnect and check that the saved pin field shows **Auto roaming**.
- **Switch networks.** Join a different Wi-Fi network in Android settings, then return and refresh. The selection resets for the new network. The previous pin stays in its original profile. WiFiPin cancels the pending save if it detects a network change before submitting.
- **Recover from an offline access point.** Try unpinning within range first. If you cannot reconnect, verify that you know the password and note any custom settings before forgetting the network in Android and joining it again. Forgetting removes the saved profile.
- **Reboot or uninstall.** A saved pin normally persists without a running Shizuku service. After a reboot, you may need to restart Shizuku before making changes. Remove unwanted pins before uninstalling.

## Compatibility and troubleshooting

| Situation | What to do |
| --- | --- |
| WPA2 / WPA3 Personal | Pinning and unpinning are available on compatible devices. Use printable ASCII passphrases of 8–63 characters for WPA2 or 1–63 for WPA3. |
| Open / Enhanced Open (OWE) | No password is needed. |
| Enterprise authentication, WEP or unknown security types | Read-only. WiFiPin shows the current connection when available. |
| Empty access point list | Check your Wi-Fi connection. Authorize Shizuku or grant precise location while using the app and enable device location. Refresh again. Android may throttle scans. |
| Android reports an existing network | Android’s confirmation screen may skip updates to a saved network. Tap the method selector above the bottom button and choose Shizuku. |
| **Retry Shizuku** | Check the service and WiFiPin’s authorization in Shizuku. The app depends on the Shizuku 13 process interface. Compatibility with other versions can vary. |

Device firmware controls whether updates are accepted. Multi-link connections, hidden networks and non-text SSIDs may behave differently. **Reading back a saved pin** and **confirming an actual connection** are separate checks.

## Permissions and data

WiFiPin does not request the `INTERNET` permission, upload scan results, retain entered passwords or read plaintext passwords stored by Android. The network name and password travel over standard input to a local process, which passes them to the Android Wi-Fi command. In system confirmation mode, Android Settings receives the configuration.

Standard mode uses Android Wi-Fi APIs and foreground location permission. Enhanced mode uses Shizuku with your approval to inspect and update the saved configuration. Shizuku provides elevated debugging access. Authorize only trusted apps, and turn off wireless debugging or revoke unnecessary grants when finished.

## Build from source

Use Windows, PowerShell 7, JDK 22 and `curl.exe`. Run these commands from the repository root.

```powershell
./test.ps1
./prepare.ps1
./build.ps1
```

- `test.ps1` runs offline logic tests and checks translated strings and format placeholders without a phone. `prepare.ps1` downloads the Android SDK components and dependencies and checks their SHA-256 digests. `build.ps1` compiles, signs and verifies `build/WiFiPin.apk`.
- The first build creates local signing files. Back up `signing/app.p12` and `signing/build.pass` together in a secure location. Never commit or share them. Use `./build.ps1 -SigningDir <private-directory>` to choose a different path. Android cannot install your self-signed build over a differently signed APK.
- The public package ID is `io.github.iloveyui.wifipin`. It installs separately from earlier internal builds. Both can affect the same Android Wi-Fi profiles.

With Shizuku running and authorized, you can optionally run this read-only USB check. It restarts the app process and reports status and counts without changing Wi-Fi settings.

```powershell
adb -d shell am instrument -w -r io.github.iloveyui.wifipin/.ReadCheck
```

`result=OK` means the command channel is available. `profile_read=true` confirms that the saved configuration was read. `matches_current=true` means the live address matches the pin. The last field can be false during automatic roaming.

## License

WiFiPin is released under the [MIT License](LICENSE). [Shizuku API](https://github.com/RikkaApps/Shizuku-API) retains its [MIT notice](deps/Shizuku-LICENSE.txt). The Shizuku manager app is distributed separately by its maintainers.
