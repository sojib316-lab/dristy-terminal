<div align="center">

# 🖥️ Dristy Terminal

### Your server, in your pocket.

**A professional native Android SSH client** — interactive terminal emulator, SFTP file manager, port forwarder, live server monitor, and an AI terminal assistant that speaks English and বাংলা.

<br />

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#download)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#tech-stack)
[![SSH](https://img.shields.io/badge/SSH-SSHJ%20%2B%20BouncyCastle-0ea5e9?style=for-the-badge)](#features)
[![Build APK](https://img.shields.io/github/actions/workflow/status/sojib316-lab/dristy-terminal/build-apk.yml?style=for-the-badge&label=APK%20Build)](https://github.com/sojib316-lab/dristy-terminal/actions/workflows/build-apk.yml)
[![Latest Release](https://img.shields.io/github/v/release/sojib316-lab/dristy-terminal?style=for-the-badge&color=22c55e)](https://github.com/sojib316-lab/dristy-terminal/releases/latest)
[![GitHub stars](https://img.shields.io/github/stars/sojib316-lab/dristy-terminal?style=for-the-badge&color=f59e0b)](https://github.com/sojib316-lab/dristy-terminal/stargazers)

### [⬇️ Download the APK](https://github.com/sojib316-lab/dristy-terminal/releases/latest)

**[Features](#features) · [Download](#download) · [Build It Yourself](#build-it-yourself) · [Security](#security) · [Tech Stack](#tech-stack)**

</div>

---

## ✨ Features

| | Feature | Details |
|---|---|---|
| 🔑 | **Every SSH auth method** | Password, public key, keyboard-interactive, key + password — OpenSSH, PEM, PKCS#8, PuTTY `.ppk`, AWS EC2 `.pem` |
| ☁️ | **AWS EC2 workflow** | `.pem` picker via Storage Access Framework, username presets (`ubuntu`, `ec2-user`, …), fingerprint inspection |
| 🖥️ | **Real terminal emulator** | Genuine SSH PTY shell, VT100/xterm-256color, 24-bit RGB, alternate screen, scrollback, multi-tab sessions |
| ⌨️ | **Extra-keys toolbar** | `Esc` `Tab` `Ctrl` `Alt` arrows `Home` `End` `PgUp` `PgDn` `Ctrl+C/D/Z`, copy/paste, light & dark themes |
| 📁 | **SFTP file manager** | Browse, create, rename, move, delete, permissions — multi-file upload/download queue with progress & retry, built-in remote editor |
| 🔀 | **Port forwarding** | Local `-L`, remote `-R`, and dynamic SOCKS5 `-D` tunnels |
| 📊 | **Live server monitor** | CPU, RAM, swap, disk, load, uptime, network, processes — straight over SSH |
| 🛠️ | **Server tools** | Confirmation-gated helpers for Nginx, Apache, PHP, MySQL, PostgreSQL, Docker, Git, systemd, logs, disk cleanup |
| 🤖 | **AI terminal assistant** | English & বাংলা natural-language commands, log diagnosis, DevOps help — with credential redaction and dangerous-command warnings |
| 🛡️ | **Zero-trust security** | Android Keystore AES-256-GCM for all secrets, strict host-key verification, optional biometric app lock |

Plus: **jump host / ProxyJump**, HTTP CONNECT & SOCKS5 proxies, in-app ED25519/RSA keypair generation, and secret-free JSON config export/import.

---

## 📥 Download

1. Go to the **[latest release](https://github.com/sojib316-lab/dristy-terminal/releases/latest)**.
2. Download **`Dristy-Terminal.apk`**.
3. Install it on your Android phone (**Android 8.0 / API 26 or newer**). Android may ask you to allow installs from your browser or file manager the first time.

> This is a **debug build** signed with a debug keystore — ideal for testing and personal use. Every push automatically builds a fresh APK with GitHub Actions and publishes it as a new release. ✅

---

## 🚀 Getting Started

1. Add a server: hostname/IP, port (usually `22`), username.
2. Choose authentication — password, or pick your private key file (`.pem`, `.ppk`, OpenSSH…).
3. Verify the host key fingerprint on first connect.
4. You're in — full terminal, SFTP, tunnels and monitoring from one app. 🎉

---

## 🛠️ Build It Yourself

You will need **JDK 17** and the **Android SDK** (compileSdk 36, minSdk 26).

```bash
git clone https://github.com/sojib316-lab/dristy-terminal.git
cd dristy-terminal
./gradlew :app:assembleDebug
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`

Run the tests (includes an embedded localhost Apache MINA SSHD server):

```bash
./gradlew :app:testDebugUnitTest
```

> Fonts and the Gradle wrapper jar are fetched automatically by the CI workflow; for a local build, Android Studio will offer to download anything missing on first sync.

---

## 🔐 Security

- All passwords, passphrases and private keys are encrypted with **Android Keystore AES-256-GCM** and stored in `noBackupFilesDir`.
- **Strict host key verification** — unknown keys prompt you, changed keys are blocked with a warning.
- Optional **biometric / device-credential app lock** with auto-lock timeout.
- Config export **strips all secrets** by default.
- The AI assistant redacts credentials and warns before dangerous commands.

---

## 🧰 Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material 3
- **SSH:** SSHJ + BouncyCastle + EdDSA
- **Storage:** Room database, Android Keystore
- **AI:** Firebase AI Logic (Gemini)
- **CI/CD:** GitHub Actions — automatic APK build & release on every push
- **Minimum Android:** 8.0 (API 26) · **Target SDK:** 36 · **Version:** 1.0.0

---

## 🤝 Contributing

Issues and suggestions are welcome. If you try the app and like it, a ⭐ on the repository helps others discover it!

<div align="center">

Made with ❤️ for people who live in the terminal

**[⬆ Back to top](#-dristy-terminal)**

</div>
