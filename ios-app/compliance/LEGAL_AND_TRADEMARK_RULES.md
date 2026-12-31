# Legal, Trademark & App Store Compliance Rules (`FilmCraft` for iOS/iPadOS)

This document codifies the mandatory guardrails from `mjmirza/app-store-compliance` and Apple App Store Review Guidelines (2.1, 2.3, 2.5.2, 4.1, 4.2, 5.1, 5.2.1) for the iOS/iPadOS version of the project.

## 1. App Naming & Brand Identity (Guidelines 4.1, 2.3, 5.2.1)
- **Working App Name:** `FilmCraft` (or `FilmCraft — Recipes for Fuji` on App Store).
- **Never** start the app name with `Fujifilm` or `Fuji`.
- **Never** imply official endorsement, sponsorship, or affiliation with FUJIFILM Corporation.
- Use **Nominative Fair Use** phrasing only to describe hardware compatibility (e.g., *"for Fujifilm X-Series cameras"*).

## 2. Mandatory Third-Party Disclaimer
Must appear in **three** places:
1. App Store Connect description.
2. In-app **About / Legal** screen (`LegalAboutView.swift`).
3. First-launch / onboarding or setup info.

Standard text:
> *FilmCraft is an independent third-party utility and is not affiliated with, endorsed by, or sponsored by FUJIFILM Corporation. FUJIFILM, X-Series, X-M5, and film simulation names are registered trademarks of FUJIFILM Corporation.*

## 3. Clean-Room Assets & Code
- **Zero** official FUJIFILM logos, typography, camera product renders, or manual screenshots.
- **Zero** binaries, LUTs, or strings extracted from FUJIFILM firmware, X RAW Studio, or XApp.
- USB communication uses only Apple's public `ImageCaptureCore` (`ICCameraDevice.requestSendPTPCommand`) over the open ISO 15740 PTP standard.
- All bundled sample photos and app icons must be original or explicitly licensed for commercial App Store distribution.

## 4. iOS-Specific Content Restrictions (Guidelines 2.3.10, 2.5.2)
- **Zero** mentions of `Android`, `APK`, `Google Play`, `FujiBridge.cmd`, `Windows`, or `GitHub Releases` self-updating inside the iOS target, `Info.plist`, or App Store metadata.
- **Zero** external executable downloads or self-updating code paths.

## 5. Bundled Recipe Catalog Trademark Hygiene (Guideline 5.2.1)
- Numerical camera settings are not copyrightable, **but** third-party film stock trademarks (`Kodak`, `Portra`, `Kodachrome`, `Ektar`, `Ultramax`, `Tri-X`, `Ilford`, `Agfa`, `Fujicolor`, `Superia`, `Reala 100`) and external photographer names (`Jeff Davenport`, etc.) **must not** be used in bundled preset names or descriptions.
- Bundled recipes must use original, descriptive names (e.g., `Warm Daylight 400`, `Editorial Urban Chrome`, `Street Contrast Mono`).
- Users remain free to name their own custom recipes however they choose locally.

## 6. Standalone Value & Hardware Review (Guidelines 2.1, 4.2)
- The app must provide complete standalone value without a camera connected (offline recipe catalog, parameter cheat sheets, and in Stage 2: Metal 3D LUT photo preview + QR export).
- Never wrap the web app in `WKWebView`; build 100% native SwiftUI + Metal.
- For App Store Review (Guideline 2.1), attach a short physical-device screen recording showing iPad mini 7 / iPhone connected via USB-C to a Fujifilm X-M5 reading and writing slots `C1`–`C4`.
