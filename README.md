# TTTBE by J²HD

A native, offline PNLE reviewer. This is an **installable Practice test build**, not a managed-device enforcement release. No nursing questions are bundled. The normal Android call screen, alarm, Home and emergency controls remain available.

## Your first morning

1. **On 0.2? Install this APK over your existing app. Do not uninstall.** Get the signed Practice APK from [GitHub Releases](https://github.com/DaniekDbs/TTTBE-Practice/releases/latest). Requires Android 9 or later. No account, device-owner enrollment, or factory reset is needed.
2. After the intro, **Set up reminders** explains notifications, call-state access on phones, and exact alarms where applicable. Choose **Continue to Practice without setup** to study without granting them. You can change these later under **Settings → Reminder permissions**. Let your reviewer import and approve authorized questions. Without notifications, use the in-app **Bedtime check-in**.
3. If you choose continuous audio, create and confirm a six-digit override code, write down the one-time offline key, select a bundled tone or local audio file, and explicitly choose **Arm continuous alarm**. An update never arms a loud alarm. Configure existing installs through **Settings → Morning alarm and sound**. **Settings → Review schedule** defaults to 7 AM reviews and 9 PM bedtime check-ins, Asia/Manila.
4. **Matutulog ka na ba?** Tap **Oo** when going to bed. **Hindi pa** opens a time picker for another check-in. The chosen time is a reminder, not automatic sleep consent. Dismissing a notification is not Yes.
5. After the next enabled morning time, open the review notification or TTTBE. A 2 AM phone check before a 7 AM start does not create a set. Android can delay reminders, especially in Doze; opening TTTBE catches up offline. Practice **cannot force questions over Android or another app at unlock**.
6. Start the set, choose an answer, then tap **Submit answer**. Read the rationale and source before **Next**. If someone calls, answer normally. For any urgent task, **Emergency exit — use my phone** immediately backgrounds Practice with no PIN, timer, or change to your session. When you reopen TTTBE it restores the assignment and exact submitted feedback. **Open phone dial pad** opens Android without dialing a number; it does not replace the lock-screen emergency dialer. To mark a day as paused, use **Pause for today**, choose a reason, wait one minute and enter the local PIN. Simply leaving never completes or pauses a set.

## Alarms and appearance

- After a confirmed bedtime, only a full eligible set can ring. A missed scheduled start can be reconciled later that same Manila day. Opening the app, answering, or finishing does not silence an active occurrence. Use **Alarm controls → Enter override code**. A wrong code leaves it pending. An incoming call does not require a code. Emergency exit keeps it quiet until you return.
- The loop uses Android's alarm audio route: wake tone, “Do your dailies now,” gap. An available offline system voice can be cached; the bundled phrase works with no voice installed. You choose alarm volume in Android. The app does not bypass Do Not Disturb, defeat a force-stop, or guarantee OEM scheduling.
- A saved offline recovery key silences the current alarm, is consumed, and opens replacement of the code and key. Keep it somewhere private off the device. TTTBE cannot retrieve secrets. Even without a key, emergency exit never requires one. **Pause for today** changes review status, not alarm state.
- Open **Settings → Appearance** for Day, Dark, Night or Follow system, exact custom hex or RGB mixing, offline reading fonts, size and spacing. The print proof uses previously answered material, or a nonclinical question from the app guide. **Apply appearance** saves locally; Cancel discards the draft and Restore defaults changes only the draft.

## Partner / reviewer

- Use only sources you have permission to process. Use `templates/questions.csv` or `templates/questions.json`; column definitions and source requirements are in `templates/REVIEWER.md`. Do not commit private source material.
- **Bank → Import a file** accepts CSV or JSON up to 6 MiB and PDF up to 48 MiB. For a PDF, the app keeps a private copy. Open a page, compare it to the worksheet, and enter a complete draft. Selectable page text can be copied on Android 15+ where supported. Older systems and scans use manual transcription. This release has no OCR engine; it never guesses an answer key.
- Open each item in **Review queue**, verify the original source, answer, rationale and metadata, then explicitly approve it. Nothing imported becomes eligible automatically. Corrections to existing records use a higher version and the same stable ID. Q&A history remains pinned to its original version.
- Insufficient material never restricts the phone. A shorter voluntary practice set is offered if possible. Finishing a carried-over set also satisfies the finish date. First exposures, current-bank coverage and retries are separate.

## Build and verification

**Settings → Updates** reports the installed edition, latest verified stable edition and last successful check. By default Practice contacts the public GitHub Releases API at most once daily when opened. Turn automatic checks off for manual-only operation. Checking sends no bank, answers, identifiers from the study database, or credentials; GitHub receives normal network information such as the IP address. Downloads happen only on request. Android controls install approval. If prompted, allow installs from TTTBE, return, and tap **Install verified update**. A pending alarm defers installation.

JDK 21, Android SDK 36 and build tools 36.1.0:

```sh
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
./gradlew :core:test :app:assembleDebug :app:assembleDebugAndroidTest
```

The local debug APK is `app/build/outputs/apk/debug/app-debug.apk`. Do not use a self-signed development build to update an official install. `./gradlew :app:assembleRelease` builds the unsigned production APK; the private publishing key is not part of the source. Only release assets are signed for learners. The separate instrumentation APK contains synthetic fixtures for disposable emulators. TTTBE does not read call logs, dial numbers, or request overlay/accessibility privileges.

The original source uses the [MIT license](LICENSE). The bundled fonts have separate SIL Open Font Licenses; see `app/src/main/assets/licenses/` for those and the edition-preset notice. The Gradle wrapper is distributed under Apache 2.0. These licenses do not cover anyone’s imported review materials.

## iPhone and iPad

There is no iOS build in this release. The reviewer, local source bank, reading preferences, and progress history can be ported. On iOS/iPadOS 26+, [AlarmKit](https://developer.apple.com/documentation/alarmkit) supports authorized system alarms that the user can stop. Earlier versions can use ordinary local notifications. Neither approach can force questions at phone unlock or guarantee a code-only alarm over other apps. Use [TestFlight](https://developer.apple.com/testflight/) for a pilot and the App Store for distribution; the Android APK updater is not an iOS installation mechanism.

**Limits:** No configuration is certified for Strict Review. This build never applies device-owner policy, enters lock task, changes the device credential, or hides notifications from other apps. Do not reset or enroll a personal phone for this build. Strict development still needs an opt-in managed-home implementation, a tested policy restore/recovery path, and a separately verified spare device with working calls, alarms and emergency access. Optional topic mix, offline OCR, and more granular subtopic reporting remain future work.
