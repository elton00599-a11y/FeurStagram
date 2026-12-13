# StudyLock

StudyLock is a native Android app (Kotlin, Jetpack Compose, Room) that keeps the apps you choose
(YouTube, Instagram, TikTok and so on) locked while homework is pending. A task can't simply be
ticked off: it is completed only when you submit proof, and the apps unlock automatically once
**every** active task has accepted proof.

| | |
|---|---|
| Language / UI | Kotlin 2.3, Jetpack Compose (Material 3), Navigation Compose |
| Storage | Room (SQLite), app-private files for references and proofs |
| Blocking | `AccessibilityService` (primary), `UsageStatsManager` foreground service (fallback) |
| Proof capture | CameraX (live photo only), Storage Access Framework (PDF), `MediaRecorder` (voice) |
| Verification | On-device image, PDF and audio checks, plus an optional Claude vision check (Anthropic Java SDK) |
| Min / target SDK | 26 (Android 8.0) / 36 |

---

## 1. How it works

```
 Add task ──► task PENDING ──► LockStateHolder: outstanding > 0 ──► apps LOCKED
                    │                                                  │
   submit proof ────┤                                                  ▼
   (photo/PDF/voice)│                          user opens Instagram ─► AccessibilityService
                    ▼                                                  sees TYPE_WINDOW_STATE_CHANGED
               VERIFYING                                               ─► HOME + BlockedActivity
                    │  on-device checks (+ optional AI)                   ("3 tasks still need proof")
          ┌─────────┴──────────┐
     ACCEPTED               REJECTED (reason shown, resubmit)
          │
   proof row + COMPLETED written in one transaction
          │
   all active tasks COMPLETED with accepted proof ─► outstanding = 0 ─► apps UNLOCKED
```

### Unlock rule

The lock state comes from one SQL query (`TaskDao.observeOutstandingCount`):

```sql
SELECT COUNT(*) FROM tasks t
WHERE t.archived = 0 AND NOT (
  t.status = 'COMPLETED' AND EXISTS (
    SELECT 1 FROM proofs p WHERE p.taskId = t.id AND p.verdict = 'ACCEPTED'))
```

A task stops counting only when its status is `COMPLETED` **and** an accepted proof row exists.
Setting the status alone does nothing. `TaskRepository.recordProof` is the only code path that sets
`COMPLETED`, and it writes the proof row and the status in the same transaction.

### Anti-circumvention rules built in

* Pending tasks can be deleted only within 5 minutes of being created, to fix a typo. After that,
  only completed tasks can be removed, by finishing the session.
* While the lock is on, you can add apps to the block list but not remove them.
* Proof photos come only from the in-app camera. There is no gallery picker, so an old photo can't be reused.
* Proofs are copied into app-private storage, so deleting or replacing the original file changes nothing.
* The block screen runs in its own task with `noHistory`, and Back goes to the home screen, never
  back into the blocked app.
* The lock state is cached in SharedPreferences. When Android restarts the process for the
  accessibility service, the lock applies straight away, before Room has loaded.
* `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` restore the monitor after a reboot or an update.
* A verification that was interrupted (process killed) is reset to `PENDING` on the next start.
  It is never left half-accepted.
* StudyLock, System UI, Settings, the dialer, emergency apps and the launcher can never be blocked.

---

## 2. Project structure

```
studylock/
├── build.gradle.kts, settings.gradle.kts, gradle.properties
├── gradle/libs.versions.toml            # all dependency versions
├── local.properties.example             # SDK path + optional AI config
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro               # R8 rules (Anthropic SDK / Jackson)
    ├── schemas/…/1.json                 # exported Room schema (for migrations)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml      # permissions, services, receiver, FileProvider
        │   ├── res/xml/accessibility_service_config.xml
        │   ├── res/xml/file_paths.xml
        │   └── java/com/studylock/app/
        │       ├── StudyLockApp.kt              # Application: builds the container
        │       ├── di/AppContainer.kt           # manual DI, app-wide CoroutineScope
        │       ├── data/
        │       │   ├── db/Entities.kt           # Task, Reference, Proof, BlockedApp + enums
        │       │   ├── db/Daos.kt               # queries incl. the unlock rule
        │       │   ├── db/StudyLockDatabase.kt
        │       │   ├── files/FileStore.kt       # private storage, SAF import, FileProvider URIs
        │       │   └── repo/                    # TaskRepository, BlockedAppRepository, SettingsRepository
        │       ├── apps/InstalledAppsProvider.kt # launchable apps for the picker
        │       ├── blocking/
        │       │   ├── BlockingPolicy.kt        # pure decision logic (unit-tested)
        │       │   ├── LockStateHolder.kt       # StateFlow<LockSnapshot> from Room + cache
        │       │   ├── AppBlockerAccessibilityService.kt  # primary detector
        │       │   ├── BlockerMonitorService.kt # foreground service: notification + UsageStats fallback
        │       │   ├── BlockEnforcer.kt         # opens the block screen (debounced)
        │       │   ├── BlockingController.kt    # starts/stops the monitor with the lock
        │       │   ├── BootReceiver.kt
        │       │   └── PermissionChecker.kt     # status + Settings intents for every permission
        │       ├── verification/
        │       │   ├── ProofSubmitter.kt        # runs checks in app scope, writes results
        │       │   ├── ProofVerifier.kt         # per-type rules (photo / PDF / voice)
        │       │   ├── ImageHeuristics.kt       # darkness / blankness / "is there writing" (unit-tested)
        │       │   ├── MediaInspector.kt        # bitmap decode + EXIF, PdfRenderer, audio duration
        │       │   ├── HomeworkVisionChecker.kt # AI check interface
        │       │   └── ClaudeVisionChecker.kt   # Claude implementation (structured JSON output)
        │       └── ui/
        │           ├── MainActivity.kt          # NavHost
        │           ├── BlockedActivity.kt       # "Instagram is locked" interstitial
        │           ├── home/  task/  proof/  apps/  setup/  common/  theme/
        ├── test/                                # JVM unit tests
        └── androidTest/                         # Room test of the unlock rule (device/emulator)
```

---

## 3. Build

Requirements: JDK 17 or newer, and Android SDK platform 36. A current Android Studio installs both.

```bash
cd studylock
cp local.properties.example local.properties   # set sdk.dir (Android Studio does this for you)
./gradlew assembleDebug                         # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest                     # JVM unit tests
./gradlew connectedDebugAndroidTest             # Room unlock-rule test, needs a device
```

Release: `./gradlew assembleRelease` builds a minified (R8) APK. Sign it with your own keystore
(`signingConfigs` in `app/build.gradle.kts`, or *Build ▸ Generate Signed Bundle* in Android Studio).

### AI verification (optional)

Without configuration, proofs go through on-device checks only:
* **Photos** are rejected if too dark, blank, or showing no writing (edge-density test).
* **PDFs** must open with `PdfRenderer` and have pages, and the first page must not be blank.
* **Voice notes** must be playable and at least 10 s long.

To also have Claude check that a photo, or page 1 of a PDF, actually shows completed homework
that matches the task, add one of these to `local.properties`:

```properties
# Recommended for production: your own backend forwards POST /v1/messages to Anthropic
# and holds the API key server-side.
anthropic.baseUrl=https://studylock-api.example.com

# Development only: a key compiled into the APK can be extracted from it.
anthropic.apiKey=sk-ant-...
```

`ClaudeVisionChecker` uses the official Anthropic Java SDK with model `claude-opus-5-5`, effort
`low` (it's a yes/no judgement) and a JSON schema (structured outputs) for
`{shows_completed_homework, confidence, reason}`. It also enables **server-side refusal fallbacks**
(`fallbacks: "default"`, beta `server-side-fallback-2026-07-01`). If the model declines, the server
retries on a fallback model. If your proxy doesn't forward beta headers, remove those two lines in
`ClaudeVisionChecker`. A proof passes when the answer is yes with confidence ≥ 0.6.

When the AI service is unreachable, *Setup ▸ Require AI check* decides what happens. Off (the
default) accepts the proof on the on-device checks alone. On keeps the task pending until the check can run.

---

## 4. Permissions: what each is for and how it is granted

| Permission | Why | How it's granted |
|---|---|---|
| `BIND_ACCESSIBILITY_SERVICE` (service) | Primary blocker: instant foreground-app detection | User: *Settings ▸ Accessibility ▸ Installed apps ▸ StudyLock app blocker ▸ On* |
| `PACKAGE_USAGE_STATS` | Fallback detector when accessibility is off | User: *Settings ▸ Apps ▸ Special app access ▸ Usage access ▸ StudyLock* |
| `SYSTEM_ALERT_WINDOW` | Lets the fallback monitor start the block screen from the background (Android 10+ rule) | User: *Special app access ▸ Display over other apps* |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | Monitor service while locked (type `specialUse`, subtype declared in the manifest) | Install-time |
| `POST_NOTIFICATIONS` | "N tasks left" ongoing notification (Android 13+) | Runtime dialog |
| `RECEIVE_BOOT_COMPLETED` | Restore the lock after reboot | Install-time |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Keep the monitor alive under Doze | System dialog |
| `CAMERA` | Live proof photos | Runtime dialog |
| `RECORD_AUDIO` | Voice-note proof | Runtime dialog |
| `INTERNET` | Optional AI check | Install-time |
| `<queries>` LAUNCHER/HOME intents | Android 11+ package visibility, to list installed apps for the picker | Manifest |

The in-app **Setup** screen (gear icon) shows the status of each item and opens the matching
Settings page. You need either the accessibility service, or usage access plus overlay,
for blocking to work. The home screen warns you until one of them is set up.

> **Sideloaded APKs on Android 13+:** the system greys out the accessibility toggle for apps
> installed outside an app store ("Restricted setting"). To allow it: *Settings ▸ Apps ▸ StudyLock ▸
> ⋮ (top right) ▸ Allow restricted settings*, then turn the service on. Apps installed from Play
> or with `adb install` aren't affected.

> **Google Play:** apps that use `AccessibilityService` for something other than helping people
> with disabilities must fill in the Accessibility API declaration and show a prominent in-app
> disclosure before sending the user to Settings. Plan the store listing around that. The service
> config already declares `canRetrieveWindowContent="false"`, so it never reads screen content.

---

## 5. Testing the blocker on a physical device

1. **Enable developer options and USB debugging** on the phone (*Settings ▸ About phone ▸ tap Build number 7×*,
   then *Developer options ▸ USB debugging*). Connect it and confirm with `adb devices`.
2. **Install:** `./gradlew installDebug` (or Run ▶ in Android Studio).
3. **Grant permissions** from StudyLock ▸ ⚙ Setup. You can also do it from the shell:
   ```bash
   # accessibility service (replaces any other enabled services; add them back with ':' if needed)
   adb shell settings put secure enabled_accessibility_services \
     com.studylock.app/com.studylock.app.blocking.AppBlockerAccessibilityService
   adb shell settings put secure accessibility_enabled 1
   # usage access + overlay (fallback path)
   adb shell appops set com.studylock.app GET_USAGE_STATS allow
   adb shell appops set com.studylock.app SYSTEM_ALERT_WINDOW allow
   adb shell pm grant com.studylock.app android.permission.POST_NOTIFICATIONS
   adb shell pm grant com.studylock.app android.permission.CAMERA
   adb shell pm grant com.studylock.app android.permission.RECORD_AUDIO
   ```
4. **Pick apps:** tap the apps icon ▸ *Select suggested*, or tick e.g. YouTube.
5. **Lock:** add a task ("Maths p. 42"). The home card turns red ("Apps locked") and the
   "1 task left" notification appears.
6. **Try to open YouTube.** It should be replaced within a fraction of a second by
   *"YouTube is locked"*. Pressing Back goes to the home screen. *Go to my tasks* opens StudyLock.
   Follow along in the log:
   ```bash
   adb logcat -s BlockEnforcer BlockerMonitor ClaudeVisionChecker
   ```
7. **Rejected proof:** open the task ▸ *Take a photo* ▸ photograph a blank wall. It should come back as *Rejected*
   with a reason, and YouTube stays locked.
8. **Accepted proof:** photograph a page with handwriting (or upload a PDF, or record 10 s or more of voice).
   The task turns *Completed*, the card turns green, the notification disappears and YouTube opens normally.
9. **Fallback path:** turn the accessibility service off, keep usage access and overlay on, add a new task,
   and open YouTube. The monitor service redirects it within about 0.6 s.
10. **Persistence:** with a pending task, reboot (`adb reboot`). After unlocking the phone, blocked apps
    are still blocked and the notification comes back.
11. **Process death:** `adb shell am kill com.studylock.app` while locked, then open a blocked app. It is
    still blocked, because the accessibility service restarts the process and uses the cached lock state.

### OEM notes
Xiaomi (MIUI/HyperOS), Huawei, Oppo/Realme and Vivo kill background services aggressively. On these
phones also enable *Autostart* for StudyLock and set battery to *No restrictions*. Some of them also
switch accessibility services off after the app is force-stopped, so check Setup again after updates.

---

## 6. Known limits

* StudyLock is a self-discipline tool, not parental control. Someone with full access to the phone
  can turn off the accessibility service or uninstall the app. For a parent-managed setup, pair it
  with Android's Family Link, or extend it with a `DeviceAdminReceiver` and a parent PIN that guards
  Setup, the block list and uninstall.
* The AI check is a deterrent, not proof of learning. It confirms that an image looks like completed
  work for the task. It does not grade the work.
* Picture-in-picture windows (e.g. YouTube PiP started before the lock) don't fire a window-state
  event until they are expanded.
