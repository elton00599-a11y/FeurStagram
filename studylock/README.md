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
| Proof capture | CameraX (live photo) or a gallery image (e.g. a screenshot of online work) |
| Widget | Jetpack Glance home-screen widget: tasks left, progress, lock status |
| Verification | Google Gemini API, free tier (`gemini-3.5-flash-lite`): only an exact "EVET" answer unlocks |
| Min / target SDK | 26 (Android 8.0) / 36 |

---

## 1. How it works

```
 Add task ──► task PENDING ──► LockStateHolder: outstanding > 0 ──► apps LOCKED
                    │                                                  │
   submit proof ────┤                                                  ▼
   (camera photo)   │                          user opens Instagram ─► AccessibilityService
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
        │       │   ├── ProofVerifier.kt         # photo only; accepts only on exact EVET
        │       │   ├── ImageHeuristics.kt       # darkness / blankness / "is there writing" (unit-tested)
        │       │   ├── MediaInspector.kt        # bitmap decode + EXIF, PdfRenderer, audio duration
        │       │   ├── HomeworkVisionChecker.kt # AI check interface
        │       │   ├── GeminiProtocol.kt        # model, prompt, request/response (unit-tested)
        │       │   └── GeminiVisionChecker.kt   # HTTP call, 30 s timeout, fail closed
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

### Photo verification (Gemini, free tier)

Proof is a photo taken with the in-app camera, or an image picked from the gallery, which is meant for
screenshots of finished online homework. PDF and voice-note proofs were removed.

A **gallery image** must have been created after the task was added (a 30-minute grace period is allowed).
Its date comes from MediaStore `DATE_TAKEN`, then EXIF, then the file's modification date. If no date is
found, or the date is older, the image is rejected. Gemini is told the image came from the gallery and gets
rules that accept a screenshot only when it shows the student's own completed online work for the task
(submitted/completed status, filled-in answers, a score). Empty forms, unrelated apps, games, answer keys
and internet images get HAYIR.

Each image:

1. is pre-checked on the phone. Black (camera photos only, since dark-mode screenshots are fine) or blank
   pictures are rejected without using free quota. This check can only reject, never accept.
2. is downscaled to at most **1024 px** on its longest side and sent to **`gemini-3.5-flash-lite`**
   (`verification/GeminiProtocol.kt`). The question is
   *"Bu fotoğraf, şu görevin gerçekten yapıldığını kanıtlıyor mu: <GÖREV>? Sadece EVET ya da HAYIR yaz."*
   `<GÖREV>` is the task's title, plus its description when it has one. A strict system instruction makes
   unrelated photos, blank pages or screens, screenshots, photos of a screen, internet or stock images,
   answer keys and unclear photos get HAYIR.
3. unlocks **only** if the answer is exactly `EVET`. Any other answer marks the task *Rejected*.
4. **fails closed.** No internet, an API error, an exhausted free quota (HTTP 429), a bad key or no answer
   within **30 s** leaves the task pending and the apps locked, with the reason shown on the task.

While the check runs, the task shows **"Kontrol ediliyor..."**.

**API key:** get a free key at aistudio.google.com (*Get API key → Create API key*, no billing) and paste it in
StudyLock ▸ ⚙ Setup ▸ *Gemini API anahtarı*. It is stored only on the phone, encrypted with an AES key held in
the Android Keystore (`data/repo/ApiKeyStore.kt`). It is never in the code, the APK or git.

On the free tier, Google may use submitted content to improve its products, so keep personal information out of proof photos.

### Home-screen widget

`widget/TasksWidget.kt` (Jetpack Glance) shows a gradient card with the number of tasks left, a progress
bar, a 🔒/🔓 lock pill and the next tasks. It is resizable: small shows the count, medium adds 2 tasks,
large adds 5. It turns mint green when everything is done, and tapping it opens StudyLock. It updates
whenever tasks or the lock change. To add it: long-press the home screen ▸ *Widgets* ▸ *StudyLock*.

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
| `INTERNET` | Gemini photo check | Install-time |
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
   adb logcat -s BlockEnforcer BlockerMonitor GeminiVisionChecker
   ```
7. **Rejected proof:** add your Gemini key in Setup. Open the task ▸ *Fotoğraf çek* ▸ photograph a wall or a random
   object. You'll see "Kontrol ediliyor...", then *Reddedildi*, and YouTube stays locked.
8. **Accepted proof:** photograph the finished page for that task. You should get *Tamamlandı*, the card turns green,
   the notification disappears and YouTube opens normally.
9. **Fail closed:** turn on airplane mode and submit a photo. The task stays pending with "İnternet bağlantısı yok"
   and nothing unlocks.
10. **Fallback path:** turn the accessibility service off, keep usage access and overlay on, add a new task,
   and open YouTube. The monitor service redirects it within about 0.6 s.
11. **Persistence:** with a pending task, reboot (`adb reboot`). After unlocking the phone, blocked apps
    are still blocked and the notification comes back.
12. **Process death:** `adb shell am kill com.studylock.app` while locked, then open a blocked app. It is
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
* The Gemini check is a deterrent, not proof of learning. A photo of old finished homework, or of a
  friend's notebook, can still pass. It checks that the work looks done and matches the task. It does not grade it.
* Picture-in-picture windows (e.g. YouTube PiP started before the lock) don't fire a window-state
  event until they are expanded.
