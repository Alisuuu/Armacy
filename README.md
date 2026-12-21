<div align="center">

<img src="core/main/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="Armacy logo" />

# Armacy

**A proot Linux terminal & Omarchy-styled Android workspace**

Ubuntu proot · Omarchy Themes & Waybar · Gradle Build Studio · Design Preview · Desktop Widgets

[![Website](https://img.shields.io/badge/website-GitHub%20Pages-eb6f92.svg)](https://alisuuu.github.io/Armacy/)
[![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-9ccfd8.svg)](https://www.android.com/)
[![License](https://img.shields.io/badge/license-GPL--3.0--or--later-a6e3a1.svg)](LICENSE)

</div>

---

## Overview

**Armacy** brings a full **Ubuntu proot** Linux environment and an **Omarchy-inspired Waybar & tiling workspace** to Android — combining a fast terminal emulator with an integrated file explorer, code editor, Android Gradle build studio, XML/Compose design previewer, Linux GUI/X11/VNC app runner, and live desktop widgets.

## Screenshots

<div align="center">
<table>
  <tr>
    <td align="center"><img src="docs/assets/showcase-terminal.webp" width="210" alt="Armacy Terminal with Omarchy Waybar" /><br /><sub><b>Ubuntu proot Shell</b> · Waybar + Wallpaper</sub></td>
    <td align="center"><img src="docs/assets/showcase-themes.webp" width="210" alt="Omarchy Theme & Wallpaper Switcher" /><br /><sub><b>Omarchy // Style</b> · Themes & Wallpapers</sub></td>
    <td align="center"><img src="docs/assets/showcase-home.webp" width="210" alt="Home Workspace & Widgets" /><br /><sub><b>Workspace Home</b> · Projects & Widgets</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/showcase-clock.webp" width="210" alt="Omarchy Clock, Calendar & Notifications" /><br /><sub><b>Clock & Notifications</b> · Linux notify-send</sub></td>
    <td align="center"><img src="docs/assets/showcase-build.webp" width="210" alt="Android Gradle Build Studio" /><br /><sub><b>Build Studio</b> · Live Gradle & SDKs</sub></td>
  </tr>
</table>
</div>

## Highlights

- **Real Ubuntu proot Environment** — Run `zsh`/`bash`, `apt`, Node.js, Python, Git, and Android build tools without root.
- **Full Omarchy Theme Support** — Install themes directly from GitHub URLs or the built-in **Omarchy Store** (`colors.toml`, `alacritty.toml`/`kitty.conf`/`ghostty.conf`, `hyprland.conf` rounding & borders, `backgrounds/`, opacity & blur, custom device wallpapers).
- **Omarchy Waybar & Clock Popup** — Live status bar with workspace switcher, quick theme switcher, and interactive clock/calendar/notifications popup (`notify-send` bridged from Linux).
- **Integrated Workspace Modes** — Switch seamlessly between Terminal, Home & Widgets, File Explorer, Embedded Code Editor, Gradle Build Studio, XML/Compose Design Preview, Apps/X11, and WebView DevTools.
- **Keyboard & Mouse Ready** — Full hardware keyboard shortcuts, Termux extra-keys row, and landscape desktop tiling mode.

---

## Credits & Acknowledgments

Armacy stands on the shoulders of awesome open-source projects. Special thanks to:

- **[Omarchy](https://omarchy.org)** ([basecamp/omarchy](https://github.com/basecamp/omarchy)) — For the iconic Waybar aesthetic, `colors.toml` theme specification, clock/calendar UX, and community theme ecosystem.
- **[OmaLauncher](https://github.com/SimonSchubert/omalauncher)** — For the widget runtime, desktop spirit, and launcher architecture inspiration.
- **[xyzterm](https://github.com/vxyzview/xyzterm)** — For the rock-solid proot Ubuntu terminal foundation and Android sandbox architecture.
- **[Xed-Editor](https://github.com/Xed-Editor/Xed-Editor)** — For the Android code editor foundation and developer tooling inspiration.

---

## Building

```bash
./gradlew assembleDebug
```
