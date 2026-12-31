# App Store Review Notes (Draft for `GrainDeck`)

Copy and finalize these 6 sections into App Store Connect **App Review Information** before submitting the release build (template source: `mjmirza/app-store-compliance`).

```text
1. SCREEN RECORDING
Demo video URL: <TBD — record physical iPad mini 7 + Fujifilm X-M5 USB session after Stage 1 & 2 verification>
The recording shows:
- App launch and offline recipe catalog browsing (no login required)
- Opening a recipe and inspecting camera parameters / Metal photo preview
- Connecting a Fujifilm X-M5 camera via USB data cable (set to USB RAW CONV./BACKUP RESTORE)
- Reading custom slots C1-C4 and writing/restoring a recipe on slot C4 via ImageCaptureCore PTP

2. APP PURPOSE
Problem it solves: Photographers using compatible digital cameras (such as Fujifilm X-M5) often manually dial 15+ custom film simulation settings into camera custom banks C1-C4.
Value it provides: GrainDeck lets photographers browse, organize, and preview custom color recipes offline on iPhone/iPad, and optionally transfer those settings directly into their camera's C1-C4 custom slots over a standard USB data cable (or Apple Lightning to USB Camera Adapter on Lightning iPhones) using Apple's ImageCaptureCore framework.

3. ACCESS INSTRUCTIONS AND TEST CREDENTIALS
Steps to reach the core features:
1. Launch the app (no account, login, or subscription is required).
2. Browse the "Recipes" tab to view built-in original color recipes and full camera parameter sheets.
3. Open the "Camera" tab. Without a camera attached, the setup checklist and diagnostic tools are visible. With a compatible PTP camera connected over USB cable in "USB RAW CONV./BACKUP RESTORE" mode, slots C1-C7 are read automatically and can be written/restored.
Test account username: N/A (no accounts or login)
Test account password: N/A

4. EXTERNAL SERVICES
Service / Purpose
None. GrainDeck operates 100% offline with zero analytics, zero tracking, and no external backend servers.

5. REGIONAL DIFFERENCES
This app works the same in every region.

6. REGULATED INDUSTRY DOCUMENTATION
N/A
```

## Nominative Fair Use & Trademark Note for Reviewer
GrainDeck is an independent third-party companion utility and is not affiliated with, endorsed by, or sponsored by FUJIFILM Corporation. All bundled sample recipes use original names and descriptions.
