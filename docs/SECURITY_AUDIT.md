# FocusFlow – Security, Functionality & Production Readiness Audit

**Audit Scope:** Full static codebase analysis, manifest/configuration inspection, dependency review, and baseline build/lint/detekt/test execution on repository `d:\Development\Flutter\Projects\FocusFlow` (branch `main`, HEAD `bcc11c6`).
**Stage:** Stage A (Read-Only Initial Audit prior to code remediation).
**Notice:** No secret or credential values are printed in this report. External cloud consoles, unpublished Firebase Cloud Functions (none present in repository), Play Console configuration, and physical Android hardware not connected to this environment are marked `Unverified`.

---

## 1. Application Architecture Summary & Tech Stack

FocusFlow (`com.focusflow.app`, `com.focusflow.app.debug` in debug builds; `minSdk 26`, `targetSdk 36`, `compileSdk 36`, Gradle `8.13`, AGP `8.13.2`, Kotlin `2.1.20`) is a single-activity native Android digital-wellbeing application organized as a 10-subproject + `:app` Gradle build:

| Layer / Module | Role | Key Verified Technologies |
| :--- | :--- | :--- |
| `:app` | Entry point (`FocusFlowApp`, `MainActivity`), single-NavHost routing (`AppNavHost`), foreground service, Accessibility service, overlay blocker, audio player, notification manager, permission adapters | Jetpack Compose BOM `2025.02.00`, Navigation Compose `2.9.0`, Hilt `2.56`, Coroutines `1.10.2`, Crashlytics, Firebase Perf, LeakCanary (debug only) |
| `:core:common` | Shared abstractions (`Clock`, `DispatcherProvider`, `Result`) | Hilt, Kotlin Coroutines |
| `:core:domain` | Domain models, `BlockingRulesEngine`, `FocusStateMachine`, `SafeListPolicy`, repository interfaces | Pure Kotlin + Coroutines (`FocusRoom`/`RoomParticipant`/`UserPresence` leak JVM `System.currentTimeMillis()` default params) |
| `:core:data` | Room (`FocusFlowDatabase` v6), 7 DAOs, 14 entities, DataStore (`OfflineUserPreferencesRepository`), WorkManager (`SyncWorker`), `AndroidUsageStatsReader`, Firebase Auth/Firestore/RTDB integrations | Room (KSP), DataStore `1.1.3`, WorkManager `2.12.0`, Firebase BOM `34.0.0`, Google Identity / Credential Manager `1.5.0-rc01` |
| `:core:designsystem` | Shared Material 3 theme, colors, typography (`Outfit` Google Font + monospace timer digits), dimensions, shapes, reusable Compose components | Compose Material 3, `ui-text-google-fonts`, `accompanist-drawablepainter` |
| `:feature:home` | Home dashboard (`HomeScreen`/`HomeViewModel`), Login (`LoginScreen`/`GoogleAuthHelper`), Onboarding (`OnboardingScreen`/`OnboardingViewModel`), Tasks (`TasksScreen`/`TasksViewModel`) | Compose, Hilt, Credential Manager (`googleid`) |
| `:feature:timer` | Focus timer & stopwatch (`TimerScreen`/`TimerViewModel`), ambient sound & task focus cards | Compose, Hilt, `AmbientAudioPlayer` |
| `:feature:stats` | Screen time, unlock & focus charts (`StatsScreen`/`StatsViewModel`), `PermissionHealthScreen`/`PermissionHealthViewModel` | Compose, Vico `2.1.2`, `UsageStatsRepository` |
| `:feature:limits` | App blocking rules, daily time/launch limits, schedules, YouTube Study Mode & Shorts/Reels toggles (`LimitsScreen`/`LimitsViewModel`) | Compose, Hilt, Coil `3.0.4` |
| `:feature:profile` | Profile, gamification summary, local privacy pledge, JSON export, account actions (`ProfileScreen`/`ProfileViewModel`) | Compose, Hilt |
| `:feature:rooms` | Focus rooms, leaderboards, study buddies (`RoomsScreen`/`RoomsViewModel`) | Compose, Hilt (`No-chat` design; **currently unreachable from `AppNavHost`**) |

### Observed Baseline Verification Results (Pre-Remediation)
- **Debug Build (`.\gradlew.bat assembleDebug`):** `BUILD SUCCESSFUL` (`app-debug.apk`: `38.78 MB`).
- **Release Build (`.\gradlew.bat assembleRelease`):** `BUILD SUCCESSFUL` (`app-release-unsigned.apk`: `13.28 MB`; R8/ProGuard enabled; unsigned because `KEYSTORE_*` values in `.env` are empty/length `0`).
- **16 KB Page-Size Native Check (`llvm-readelf.exe -l` on `app-debug.apk` `lib/arm64-v8a/*.so`):** Both `libandroidx.graphics.path.so` and `libdatastore_shared_counter.so` report `LOAD` `align 0x4000` (16 KB) with `extractNativeLibs="false"`.
- **Android Lint (`.\gradlew.bat :app:lintDebug`):** **FAILED** (`EXIT_LINT=1`), **1 Error** (`[QueryAllPackagesPermission]` on `app/src/main/AndroidManifest.xml:11`) and **99 Warnings** (including `[BatteryLife]`, `[DiscouragedApi]`, `[ObsoleteSdkInt]`, `[UnusedResources]`, `[IconLocation]`, `[OldTargetApi]`, `[UnusedAttribute]`, `[UseKtx]`, `[GradleDependency]`, `[NewerVersionAvailable]`). Older single-module `app/build/reports/lint-results-debug.txt` also flagged `[InlinedApi]` on `ForegroundAppDetector.kt:206` and `[IconXmlAndPng]`.
- **Detekt (`.\gradlew.bat detekt`):** **FAILED** (`552` findings: `MagicNumber` 430, `LongMethod` 50, `MaxLineLength` 22, `LongParameterList` 12, `CyclomaticComplexMethod` 11, `UnusedParameter` 6, `VariableNaming` 4, `TooManyFunctions` 2, `NestedBlockDepth` 2, `UnusedPrivateProperty` 2, `TooGenericExceptionCaught` 2, `ComplexCondition` 2, `LoopWithTooManyJumpStatements` 1, `DestructuringDeclarationWithTooManyEntries` 1, `UnusedPrivateMember` 1, `LargeClass` 1, `FunctionNaming` 1, `MatchingDeclarationName` 1, `ReturnCount` 1).
- **Unit Tests (`testDebugUnitTest`):**
  - `:core:common`: `4/4` passed (`ResultTest` 3, `ClockTest` 1).
  - `:core:domain`: `21/21` passed (`BlockingRulesEngineTest` 10, `FocusStateMachineTest` 11).
  - `:core:data`: `11/11` passed (`OfflineFocusSessionRepositoryTest` 4, `OfflineTaskRepositoryTest` 7).
  - `:feature:limits`: `8/8` passed (`LimitsViewModelTest`).
  - `:feature:profile`: `4/4` passed (`ProfileViewModelTest`).
  - `:feature:stats`: `6/6` passed (`StatsViewModelTest`).
  - `:feature:timer`: `11/11` passed (`TimerViewModelTest`).
  - `:feature:home`: `LoginViewModelTest` (`11/11`), `OnboardingViewModelTest` (`7/7`), `TasksViewModelTest` (`5/5`) passed when isolated; **`HomeViewModelTest` hung indefinitely** in `HomeViewModelTest.pauseFocus_and_resumeFocus_updatesSessionStateCorrectly` (`HomeViewModelTest.kt:253`) spinning `TestCoroutineScheduler.advanceUntilIdleOr` (`108,062 ms` CPU captured via `jstack`).
  - `:feature:rooms`: `0` unit tests (`NO-SOURCE`).
  - `:app`: `0` unit tests (`NO-SOURCE`).
- **Instrumentation / UI / Migration Tests (`androidTest`):** **0 tests** across all 11 subprojects.

---

## 2. Feature Inventory

| Feature | Status | Primary Files | Dependencies | Known Functional / Bug Issues | Security & Privacy Risks | Performance Risks | Test Coverage |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Splash / App Startup & Routing** | Partially Broken | `MainActivity.kt`, `AppNavHost.kt`, `AppNavViewModel.kt`, `FocusFlowApp.kt` | Hilt, Navigation Compose, `AuthRepository` | `ROUTE_ONBOARDING` and `ROUTE_ROOMS` unreachable from login/home/bottom nav; no dedicated Settings screen; `MainActivity` forces light system bars/white surface ignoring dark preference | Stale/anonymous auth conflicts prevent deterministic sign-out routing | Compose Startup + Font download | `0` navigation UI tests |
| **Onboarding** | Implemented (Unreachable) | `OnboardingScreen.kt`, `OnboardingViewModel.kt`, `OnboardingModel.kt` | Hilt, `UserPreferencesRepository` | Route defined in `AppNavHost` but never navigated to on first run | None confirmed | None major | `OnboardingViewModelTest` (`7/7` unit); `0` UI tests |
| **Authentication (Anonymous + Google)** | Broken / Insecure Session Lifecycle | `LoginScreen.kt`, `LoginViewModel.kt`, `GoogleAuthHelper.kt`, `FirebaseAuthRepository.kt` | Firebase Auth, Credential Manager, `googleid` | `app/google-services.json` has `oauth_count=0` & `.env` `FIREBASE_WEB_CLIENT_ID` is empty (`len=0`); `ProfileViewModel` forces `signInAnonymously()` in `init`, `signOut`, and `deleteAccount` | Cross-account data leak on UID change (`OfflineTaskRepository` uploads old Room rows into new UID); incomplete account deletion; stale Room/WorkManager/widget state after logout | None major | `LoginViewModelTest` (`11/11` unit); `0` integration/auth-switch tests |
| **Home Dashboard** | Implemented w/ Ticker Hang | `HomeScreen.kt`, `HomeViewModel.kt` | `FocusSessionRepository`, `TaskRepository`, `UsageStatsRepository`, `FocusSessionServiceManager` | Competing 1s UI ticker races service on `completeSession()`; `HomeScreen.kt:417` unused parameter | None direct | Redundant 1s state recomputations | `HomeViewModelTest` **HANGS** (`L253`); `0` UI tests |
| **Focus Timer & Stopwatch** | Implemented w/ Reliability Gaps | `TimerScreen.kt`, `TimerViewModel.kt`, `FocusStateMachine.kt`, `OfflineFocusSessionRepository.kt`, `FocusSessionDao.kt`, `FocusSessionService.kt` | Room, DataStore, `Clock`, `FocusSessionServiceManager` | Uses wall-clock `System.currentTimeMillis()` rather than monotonic `SystemClock.elapsedRealtime()`; no `BOOT_COMPLETED`/`TIME_CHANGED` recovery; 3 competing tickers; `ACTION_STOP` marks completed; `TimerScreen.kt:687` calls `AppOpsManager` directly; `TimerViewModel` writes Room+WorkManager+Firestore every 1s for task progress | Device clock change completes sessions early & mints unearned XP/streaks; missing active-session DB exclusivity | Excessive 1s DB + WorkManager churn while timer runs | `FocusStateMachineTest` (`11/11`), `OfflineFocusSessionRepositoryTest` (`4/4`), `TimerViewModelTest` (`11/11`); no clock/reboot tests |
| **Strict Focus Mode** | Partially Broken | `TimerViewModel.kt`, `BlockingRulesEngine.kt`, `BlockerOverlayManager.kt` | `UserPreferencesRepository`, `SafeListPolicy` | Overlay blocks non-safelisted apps only while `SessionState.RUNNING`; dialer/settings safe-list bypass possible for spoofed `com.focusflow.*` package | None coercive against OS uninstall; `SafeListPolicy` prefix bug weakens boundaries | Same as foreground detector | Covered partially in `BlockingRulesEngineTest` |
| **App Blocking, Limits & Schedules** | Major Gaps | `ForegroundAppDetector.kt`, `BlockingRulesEngine.kt`, `SafeListPolicy.kt`, `BlockSchedule.kt`, `BlockerOverlayManager.kt`, `LimitsViewModel.kt`, `LimitsScreen.kt` | Room (`BlockingDao`), DataStore, `UsageStatsManager`, `WindowManager` | Detector only starts during `SessionState.RUNNING` (always-blocked, schedules, limits dead when idle); `consumedDurationTodayMs=0` & `launchCountToday=0` hardcoded -> limits never trigger; `BlockSchedule.isActiveAt` broken across midnight; overlay doesn't update app label when switching blocked apps; all strings hardcoded in Kotlin | `QUERY_ALL_PACKAGES` Play violation; `SafeListPolicy` prefix `startsWith("com.focusflow")` allows bypass; `ForegroundAppDetector.kt:141` `Log.d` logs blocked package names; `LimitsViewModel.kt:115` hardcodes `isAccessibilityEnabled = true` bypassing Play disclosure | Polls `UsageStatsManager` + 7 DB `first()` calls + 2 Package/Telecom IPCs every `800ms`! Heavy CPU/battery drain; `ScreenStateReceiver` sets interactive even on lock screen | `BlockingRulesEngineTest` (`10/10`), `LimitsViewModelTest` (`8/8`); missing `BlockSchedule` midnight & `SafeListPolicy` bypass tests |
| **Accessibility Service & Study Mode / Shorts** | Partial / Non-Compliant Gaps | `FocusAccessibilityService.kt`, `OfflineAdvancedBlockingRepository.kt`, `OfflineStudyModeRepository.kt`, `StudyModeCard.kt` | Android `AccessibilityService`, Room | Matches raw substrings `"shorts"`/`"reels"` in view text/desc; incomplete `BlockingSignals` (`userEssentials`, `emergencyPass`, safe-list role flags omitted); `onEmergencyPass = {}` no-op; duplicated coroutine collectors on reconnect; `RemoteDetectionSelectors` hardcoded instead of Firebase Remote Config; component intent string malformed (`AndroidPermissionChecker`) | Hardcoded `LimitsViewModel.isAccessibilityEnabled = true` undermines mandatory prominent disclosure gate; no persisted consent record; no Advanced Protection Mode check | Event-driven window changes; collector leak increases load on reconnect | `0` tests on `FocusAccessibilityService` or `OfflineStudyModeRepository` |
| **Task Management** | Implemented w/ Sync Leaks | `TasksScreen.kt`, `TasksViewModel.kt`, `OfflineTaskRepository.kt`, `TaskDao.kt`, `TaskEntity.kt` | Room, Firestore | Uses `System.currentTimeMillis()` defaults in `TaskEntity`/`OfflineTaskRepository`; unused param `TasksScreen.kt:139` | `OfflineTaskRepository` keeps permanent `@Singleton` Firestore listener outside screen visibility and uploads prior user's tasks to new UID on account switch | Unnecessary periodic DB/sync writes | `OfflineTaskRepositoryTest` (`7/7`), `TasksViewModelTest` (`5/5`) |
| **Daily Goals, Statistics & Usage Tracking** | Partial / Accuracy Bugs | `StatsScreen.kt`, `StatsViewModel.kt`, `AndroidUsageStatsReader.kt`, `OfflineUsageStatsRepository.kt`, `FocusSessionDao.kt`, `UsageDao.kt` | `UsageStatsManager`, Room, Vico | `AndroidUsageStatsReader` sums `INTERVAL_DAILY` without bucket boundary filtering/dedup (double counting); `FocusSessionDao` includes `ABORTED` sessions in completed session count/lists; `StatsViewModel` launches triple overlapping scans and attributes orphan time to `"12 PM"`; hardcoded strings in `ScreenTimeSummaryCard`/`TimeRangeSelector`; `42.dp` touch target in `StatsHeader` | Local usage data not isolated per user / cleared on logout | Triple concurrent 31-day `UsageStatsManager` scans on resume/tab init | `StatsViewModelTest` (`6/6`) |
| **Streaks & Achievements / Gamification** | Partial / Integrity Risk | `HomeViewModel.kt`, `ProfileViewModel.kt`, `FirestoreSyncRepository.kt`, `GamificationSummaryCard.kt` | Room, Firestore | No atomic/idempotent XP/streak engine; `ProfileScreen` & `ProfileViewModel` lack persisted profile editing; `ProfileViewModel.onUpdateDisplayName` only mutates memory | Client writes `totalFocusMinutes` directly to `/users/{uid}`; device clock changes corrupt session completion & streaks | None | Minimal (`ProfileViewModelTest` `4/4`) |
| **Ambient Sounds** | Non-Functional / Defective | `DefaultAmbientAudioPlayer.kt`, `AmbientSoundCard.kt`, `AmbientSoundDialog.kt` | `MediaPlayer`, `AudioManager` | Zero raw audio files exist in `app/src/main/res/raw` or APK; `startPlayback` returns `true` when `resId == 0`; `getIdentifier` reflection warning; driven by `TimerViewModel` instead of `FocusSessionService`; missing `ACTION_AUDIO_BECOMING_NOISY` receiver | None | Potential MediaPlayer leak / silent failure | `0` tests |
| **Notifications & Background Services** | Partial Gaps | `FocusNotificationManager.kt`, `FocusSessionService.kt`, `FocusSessionServiceManager.kt`, `SyncWorker.kt`, `ScreenStateReceiver.kt` | Android `Service`, `NotificationManager`, WorkManager | `FocusSessionService` leaks child coroutines in `collectLatest`; `ACTION_STOP` calls `completeSession`; `ScreenStateReceiver` omits `RECEIVER_NOT_EXPORTED`; no `BOOT_COMPLETED`/`TIME_CHANGED` receivers; no daily goal/schedule notifications despite docs/spec | Minimal (`PendingIntent.FLAG_IMMUTABLE` used correctly) | `ScreenStateReceiver` wakes detector on lock screen (`ACTION_SCREEN_ON`) | `0` tests |
| **Home Screen Widgets** | Not Implemented | None found | N/A | Listed as potential module in prompt; no AppWidget/Glance implementation in repo (rule §2: do not introduce unless asked) | N/A | N/A | N/A |
| **User Profile & Data Export** | Broken Auth & JSON Injection | `ProfileScreen.kt`, `ProfileViewModel.kt`, `FirestoreSyncRepository.kt`, `DataExportDialog.kt` | `AuthRepository`, `SyncRepository`, Firestore | `ProfileScreen` falls back to `"Atul Bhagwat"` when name is blank; `ProfileViewModel` forces anonymous sign-in in `init`/`signOut`/`deleteAccount`; unused `formatFocusDuration`/`FallbackScreenBg` | JSON export built via unescaped string interpolation (`exportUserDataJson`); incomplete account deletion leaves Firestore subcollections/RTDB/rooms orphaned | Export limits to top 100 sessions | `ProfileViewModelTest` (`4/4`) |
| **Focus Rooms, Leaderboard & Friends** | Unreachable / Fake Fallbacks / Insecure Rules | `RoomsScreen.kt`, `RoomsViewModel.kt`, `FirestoreFocusRoomRepository.kt`, `FirestoreLeaderboardRepository.kt`, `FirestoreFriendsRepository.kt`, `FirebasePresenceRepository.kt`, `firestore.rules` | Firestore, Firebase RTDB | Screen unreachable in `AppNavHost`; hardcoded strings (no `strings.xml`); `LeaderboardRepository` seeds fake users (`starter_1`..); `FriendsRepository` creates fake local friend `user_$code`; `SYSTEM.currentTimeMillis()` used directly | `/rooms/{roomId}` allows any signed-in user to `update` (`hostUserId` takeover) & read plaintext `accessCode`; `/leaderboards` allows client self-writes; no `database.rules.json` in repo | Unbounded RTDB/Firestore listeners if wired without lifecycle scoping | `0` tests in `:feature:rooms` |
| **Local Persistence (Room / DataStore)** | Migration & Hygiene Risk | `FocusFlowDatabase.kt`, `DataModule.kt`, 7 DAOs, 14 entities, `OfflineUserPreferencesRepository.kt` | Room v6, DataStore | `.fallbackToDestructiveMigration()` wipes user data on upgrade; `exportSchema = false` (`schemas/` missing); no account isolation or logout cleanup | Usage/session/app lists unencrypted (acceptable per local-only threat model only if cleared on sign-out & excluded from backups) | Missing indexes on `epochDay`, `startedAtEpochMs`, `status`; full-table flows | `OfflineFocusSessionRepositoryTest` (`4/4`), `OfflineTaskRepositoryTest` (`7/7`); `0` migration tests |
| **Cloud Sync** | Partial / Client-Trusted | `FirestoreSyncRepository.kt`, `SyncWorker.kt`, `OfflineTaskRepository.kt` | Firestore, WorkManager | Uploads top 100 sessions unconditionally without `syncedAt`/delta state or download restore; no periodic/conflict-safe deletion | Client-computed totals written directly to `/users/{uid}`; cross-account task upload bug | Repeatedly re-uploads top 100 sessions on every sync | `0` tests on `FirestoreSyncRepository` / `SyncWorker` |

---

## 3. Threat Model & Trust Boundaries

| Trust Boundary | Untrusted Side | Trusted Side | Required Control & Current Gap |
| :--- | :--- | :--- | :--- |
| **B1: Mobile Client <-> Firebase Backend (Firestore / RTDB)** | Modified Android APK / rooted client / crafted REST calls | Firestore Security Rules, RTDB Rules, Cloud Functions | Mobile client is untrusted. **Gap:** `firestore.rules` lets clients write `/leaderboards`, mutate any field on `/rooms/{roomId}`, and read private room `accessCode`s; client writes `totalFocusMinutes`; no RTDB rules or Cloud Functions exist in repo. |
| **B2: Android OS <-> FocusFlow System Components** | External apps, system broadcasts, accessibility events, IPC callers | `MainActivity`, `FocusSessionService`, `FocusAccessibilityService`, receivers | Explicit component export & receiver export flags, explicit/immutable `PendingIntent`s, URI/extra validation. **Gap:** dynamic `ScreenStateReceiver` missing `RECEIVER_NOT_EXPORTED`; `FocusAccessibilityService` exposed to events without strict state/permission verification. |
| **B3: FocusFlow UI/App <-> Blocking Engine & Safe List** | Bypass attempts (clock manipulation, package-name spoofing, overlay race) | `BlockingRulesEngine`, `SafeListPolicy`, `FocusStateMachine` | Exact package identity checks (`==`), monotonic elapsed-time tracking, safe-list immunity for emergency/dialer/settings/launcher/self. **Gap:** `SafeListPolicy` uses `startsWith("com.focusflow")`, wall clock used for timer, daily limits read `0`. |
| **B4: Multi-Account Local Cache (Room & DataStore)** | Previous signed-in user / guest account | Current authenticated user (`uid`) | Account-scoped storage or atomic cache/DB/preference clear on logout/switch. **Gap:** logout/account switch leaves Room intact and `OfflineTaskRepository` uploads prior user's tasks to new UID. |
| **B5: Device OS <-> Accessibility & Privacy Disclosures** | Over-collection of screen UI text/package usage logs | On-device ephemeral inspection only | Never log/store/transmit screen contents or package usage; prominent disclosure consent before Accessibility activation. **Gap:** `Log.d` logs foreground package names; `"shorts"`/`"reels"` inspected via raw view text; `isAccessibilityEnabled = true` hardcoded in `LimitsViewModel`. |

---

## 4. Complete Audit of 30 Vulnerability Categories (Section 5)

| # | Category | Applicability | Status | Summary Finding / Reference |
| :---: | :--- | :--- | :--- | :--- |
| **01** | Broken Access Control | Applicable | **Confirmed** | Client-controlled logout bypass via forced anonymous login (`ProfileViewModel`), `/rooms` unrestricted updates & `/leaderboards` client writes (`firestore.rules`), cross-account Room persistence (`SEC-01`, `SEC-02`, `SEC-03`, `SEC-04`). |
| **02** | IDOR / BOLA | Applicable | **Confirmed** | `/rooms/{roomId}` allows any authenticated user to update any room doc (overwrite `hostUserId`, kick/edit), plaintext `accessCode` readable across users (`SEC-01`). Local Room tables have no `uid` partitioning (`SEC-04`). |
| **03** | Exposed API Keys | Applicable | **Confirmed / Low-Info** | `.gitignore` excludes `.env`, `google-services.json`, `local.properties` cleanly (verified not in git history). `app/google-services.json` contains Firebase Android API key (public client config; GCP key restriction is `Unverified`), while `.env` keys (`YOUTUBE_DATA_API_KEY`, `FIREBASE_WEB_CLIENT_ID`, `KEYSTORE_*`) are empty (`len=0`). No private API keys or service accounts in APK/source (`SEC-05`, `SEC-06`). |
| **04** | Price Manipulation | Not Applicable | **Not Applicable** | Inspected all 11 modules: no Play Billing SDK dependency or payment/IAP checkout logic exists (`PLAY_BILLING_PUBLIC_KEY` in `.env.example`/`.env` is unused). |
| **05** | Negative Quantity & Invalid Input Exploits | Applicable | **Confirmed** | `DailyAppLimit` (`dailyTimeLimitMs`, `dailyLaunchLimit`), `FocusRoom` (`targetDurationMinutes`), `FocusTask`, and `BlockSchedule` (`startMinuteOfDay`, `endMinuteOfDay`) lack domain/repository validation against negative/out-of-range values (`SEC-11`). |
| **06** | Fake Payment | Not Applicable | **Not Applicable** | No billing, subscription, or purchase flow exists in the repository. |
| **07** | Coupon & Reward Abuse | Applicable | **Confirmed** | Device wall clock (`System.currentTimeMillis()`) drives timer completion; client writes `totalFocusMinutes` to `/users/{uid}` and XP/rank to `/leaderboards`; `completeSession` lacks atomic idempotency guard (`SEC-02`, `SEC-16`, `FUNC-01`). |
| **08** | Privilege Escalation | Applicable | **Confirmed** | Any authenticated user can mutate `hostUserId` on `/rooms/{roomId}` to seize host control; clients can write self leaderboard entries (`SEC-01`, `SEC-02`). |
| **09** | Authentication & OTP Bypass | Applicable | **Confirmed** | OTP does not exist (N/A for OTP). For Google/Firebase Auth: `ProfileViewModel` forces `signInAnonymously()` in `init`/`onSignOutClicked`/`onDeleteAccountClicked`; `app/google-services.json` has `oauth_count=0` and `.env` `FIREBASE_WEB_CLIENT_ID` is empty (`len=0`) breaking Google Sign-In (`SEC-03`, `SEC-05`). |
| **10** | Prompt Injection | Not Applicable | **Not Applicable** | No LLM / generative AI SDK or prompt pipeline exists in FocusFlow. |
| **11** | Cross-Site Scripting | Not Applicable | **Not Applicable** | Codebase contains zero `WebView`, HTML rendering (`loadData`/`evaluateJavascript`), or JS web admin surfaces (confirmed via `task-260` source scan). |
| **12** | Malicious File Upload | Not Applicable | **Not Applicable** | No file/image/audio upload, `FileProvider`, or user document import flows exist in the codebase. |
| **13** | Environment Variable Exposure | Applicable | **No Issue Found** | `.env`, `local.properties`, `app/google-services.json`, and `*.jks`/`*.keystore` are excluded in `.gitignore`, absent from git history, and absent from `app-debug.apk` assets (`task-260`, `step 413`). Note: `.env` release signing/Web Client config is empty (`SEC-05`). |
| **14** | SQL / NoSQL Injection | Applicable | **Confirmed (JSON)** / **No Issue Found (SQL)** | All Room DAO queries use compile-time `@Query` / bound parameters (`No Issue Found`). However, `FirestoreSyncRepository.exportUserDataJson()` builds JSON via raw string interpolation of `t.title` / `t.name`, enabling JSON structure corruption/injection (`SEC-09`). |
| **15** | JWT Vulnerabilities | Applicable | **Unverified / Partial** | Official Firebase Auth & Credential Manager SDKs manage ID tokens; no custom JWT parser exists. Backend token verification cannot be verified because no backend/Cloud Functions source exists in workspace (`FIREBASE_WEB_CLIENT_ID` missing prevents end-to-end Google Sign-In token test). |
| **16** | Rate Limit Bypass & DoS | Applicable | **Confirmed** | Client-side resource exhaustion: `ForegroundAppDetector` polls every `800ms` with 7 DB/DataStore reads + 2 IPC calls; `TimerViewModel` triggers DB+WorkManager writes every `1s`; `StatsViewModel` fires triple overlapping 31-day usage scans; `HomeViewModelTest` spins forever (`FUNC-01`, `FUNC-02`, `FUNC-04`). Backend rate limiting on `/rooms`/`/friends` queries is absent/`Unverified`. |
| **17** | Row-Level Security & DB Access Rules | Applicable | **Confirmed** | `firestore.rules` permits arbitrary `/rooms/{roomId}` updates, plaintext `accessCode` reads, and self-writable `/leaderboards` (`SEC-01`, `SEC-02`); `database.rules.json` for Firebase RTDB (`FirebasePresenceRepository`) is absent from repository (`SEC-10`). |
| **18** | Predictable Security Tokens | Applicable | **Confirmed** | `FocusRoom` `accessCode` / `inviteCode` generation in client repositories uses non-CSPRNG/client-side code without server validation (`SEC-01`, `SEC-10`). |
| **19** | Cross-Site Request Forgery | Not Applicable | **Not Applicable** | No cookie-based web sessions, browser OAuth state, or WebViews exist; uses native Firebase bearer tokens & Credential Manager. |
| **20** | CORS Misconfiguration | Not Applicable | **Not Applicable** | No browser-facing HTTP server or web API backend exists in this repository. |
| **21** | Server-Side Request Forgery | Not Applicable | **Not Applicable** | No server-side URL fetcher exists; external intents (`AndroidPermissionChecker`, `GoogleAuthHelper`) open fixed Android Settings intents or SDK flows. Remote image URLs (`thumbnailUrl`, `photoUrl`) lack strict `https://` scheme validation (`SEC-17`). |
| **22** | Insecure Session Management | Applicable | **Confirmed** | `signOut()` leaves Room DB, DataStore, and WorkManager sync jobs active; `ProfileViewModel` silently re-signs in anonymously; `deleteAccount()` leaves Firebase subcollections & RTDB presence intact and swallows `FirebaseAuthRecentLoginRequiredException` (`SEC-03`, `SEC-04`). |
| **23** | OAuth / SSO Vulnerabilities | Applicable | **Confirmed** | Official Credential Manager + `googleid` + Firebase Auth SDK used (no WebView auth); however `app/google-services.json` has `oauth_count=0` and `.env` `FIREBASE_WEB_CLIENT_ID` is empty (`len=0`), breaking OAuth configuration (`SEC-05`). Re-auth on account deletion unimplemented (`SEC-03`). |
| **24** | Prototype Pollution | Not Applicable | **Not Applicable** | Pure Kotlin/Gradle codebase; zero JavaScript/Node.js runtime or Cloud Functions code in repository. |
| **25** | ReDoS | Applicable | **No Issue Found** | Source inspection showed no complex/nested-quantifier regex validation on untrusted input (`ForegroundAppDetector`, `FocusAccessibilityService`, `TaskDao` use exact equality or simple string ops). |
| **26** | WebSocket Hijacking | Not Applicable | **Not Applicable** | No raw WebSockets used (Firebase Realtime Database SDK manages TLS transport via Google Play Services / Firebase SDK). |
| **27** | Server-Side Template Injection | Not Applicable | **Not Applicable** | No server-side template engine exists. |
| **28** | Dependency Vulnerabilities | Applicable | **Confirmed** | Lint flagged release-candidate dependency `androidx.credentials:credentials*:1.5.0-rc01` (stable `1.6.0` available), transitive `androidx.biometric:1.1.0` merging unused `USE_BIOMETRIC`/`USE_FINGERPRINT` permissions, and outdated Firebase/AGP/Kotlin/Coil/Vico versions (`SEC-13`). Local offline vulnerability DB scan (`dependency-check`) not configured in Gradle (`Unverified` for CVEs in offline mode). |
| **29** | Mass Assignment | Applicable | **Confirmed** | `firestore.rules` allows clients to pass arbitrary fields when writing `/users/{uid}`, `/rooms/{roomId}` updates, and `/leaderboards/{boardId}/entries/{entryId}`, enabling overwrites of `hostUserId`, `participantCount`, `totalFocusMinutes`, `xp`, `rank`, `streakDays` (`SEC-01`, `SEC-02`). |
| **30** | Security Misconfiguration | Applicable | **Confirmed** | Debug APK ships LeakCanary `READ/WRITE_EXTERNAL_STORAGE` (debug only, acceptable), while release merged manifest carries `QUERY_ALL_PACKAGES` (Lint Error), unused `USE_BIOMETRIC`/`USE_FINGERPRINT`, `AD_ID` permissions undisclosed in `DATA_SAFETY_MAPPING.md`, default `allowBackup="false"` paired with untouched `data_extraction_rules.xml`, missing release signing keystore, `fallbackToDestructiveMigration()`, `exportSchema = false`, and release `Log.d` logging (`SEC-08`..`SEC-18`). |

---

## 5. Detailed Findings (Section 35 Standard Format)

> Allowed statuses used strictly: `Confirmed`, `Unverified`, `No Issue Found`, `Not Applicable`.

---

### CRITICAL SEVERITY FINDINGS

#### SEC-01 — Unrestricted `/rooms` Updates & Plaintext Private Room Access Codes
- **Finding ID:** `SEC-01`
- **Vulnerability name:** Broken Access Control / IDOR / Privilege Escalation (Firestore `/rooms`)
- **Severity:** Critical
- **Applicability:** Applicable
- **Affected feature:** Focus Rooms (`:feature:rooms`, `:core:data`)
- **File path:** `firestore.rules`, `core/data/src/main/kotlin/com/focusflow/core/data/social/FirestoreFocusRoomRepository.kt`
- **Line number:** `firestore.rules` L40-46; `FirestoreFocusRoomRepository.kt` L128-132
- **Evidence:** `firestore.rules` L41-44 states `allow read: if isAuthenticated(); allow create: if isAuthenticated() && request.resource.data.hostUserId == request.auth.uid; allow update: if isAuthenticated();`. `FirestoreFocusRoomRepository.kt` checks `room.accessCode` solely in client Kotlin before joining.
- **Root cause:** Security rules authorize any authenticated user to read private rooms (exposing plaintext `accessCode` to unauthorized clients) and mutate any field of any room document without verifying `hostUserId` or restricting writable fields (`participantCount`, `hostUserId`, `isPrivate`, `accessCode`).
- **Potential impact:** Any signed-in user can hijack room ownership (`hostUserId`), kick/alter active rooms, spoof participant counts, or bypass private room access codes.
- **Recommended solution:** Enforce field-level `allow update` rules separating host edits vs participant join/leave (or move room join/accessCode verification to Cloud Functions), never store or expose plaintext `accessCode` in publicly readable room documents (store access code hash/private subdoc checked server-side), and validate participant membership via `participants/{uid}` subcollection rules.
- **Implemented solution:** Pending approval.
- **Regression test:** Firestore Emulator security rule unit test suite testing two UIDs (host vs non-host vs unauthorized private join).
- **Verification result:** Confirmed by rule & repository inspection; runtime rule behavior `Unverified` (Firebase Emulator tests absent).
- **Current status:** `Confirmed`

---

#### SEC-02 — Client-Authoritative Leaderboards & Profile Gamification Metrics
- **Finding ID:** `SEC-02`
- **Vulnerability name:** Privilege Escalation / Reward Abuse / Mass Assignment (Firestore `/leaderboards` & `/users`)
- **Severity:** Critical
- **Applicability:** Applicable
- **Affected feature:** Leaderboards, Profile, Gamification Sync (`:core:data`, `:feature:rooms`, `:feature:profile`)
- **File path:** `firestore.rules`, `core/data/src/main/kotlin/com/focusflow/core/data/social/FirestoreLeaderboardRepository.kt`, `core/data/src/main/kotlin/com/focusflow/core/data/sync/FirestoreSyncRepository.kt`
- **Line number:** `firestore.rules` L48-51; `FirestoreSyncRepository.kt` L115-124
- **Evidence:** `firestore.rules` L50 grants `allow write: if isOwner(entryId);` on `/leaderboards/{boardId}/entries/{entryId}`. `FirestoreSyncRepository.performSync()` writes client-computed `totalFocusMinutes` directly to `/users/{uid}`. `AGENTS.md` ("Anything affecting fairness (XP, streaks, leaderboards) is validated server-side") directly forbids client writes here.
- **Root cause:** Lack of server-side Cloud Functions validation; client directly uploads computed aggregates to `/users/{uid}` and `/leaderboards`.
- **Potential impact:** Any authenticated user or tampered client can forge arbitrary XP, streaks, ranks, and focus minutes on global/friends leaderboards.
- **Recommended solution:** Lock `/leaderboards/**` writes to `allow write: if false;` (Cloud Functions / Admin SDK only), protect server-derived fields (`xp`, `level`, `coins`, `currentStreakDays`, `longestStreakDays`, `totalFocusMinutes`) on `/users/{uid}` in `firestore.rules` from client mutation, and move leaderboard aggregation & streak validation to trusted Cloud Functions (documenting backend deployment requirement if functions repo is external).
- **Implemented solution:** Pending approval.
- **Regression test:** Firestore Emulator test confirming client writes to `/leaderboards` and protected `/users/{uid}` fields are denied.
- **Verification result:** Confirmed by inspection of `firestore.rules` and `FirestoreSyncRepository.kt`.
- **Current status:** `Confirmed`

---

#### SEC-03 — Forced Anonymous Re-Authentication Blocks Logout & Account Deletion Cleanup Is Incomplete
- **Finding ID:** `SEC-03`
- **Vulnerability name:** Authentication Bypass / Insecure Session Management
- **Severity:** Critical
- **Applicability:** Applicable
- **Affected feature:** Authentication, Profile Logout & Delete Account (`:feature:profile`, `:core:data`, `:app`)
- **File path:** `feature/profile/src/main/kotlin/com/focusflow/feature/profile/ProfileViewModel.kt`, `core/data/src/main/kotlin/com/focusflow/core/data/auth/FirebaseAuthRepository.kt`
- **Line number:** `ProfileViewModel.kt` L186-241; `FirebaseAuthRepository.kt` L110-130
- **Evidence:** `ProfileViewModel.init` (L186-190) calls `authRepository.signInAnonymously()` unconditionally even when signed in via Google. `onSignOutClicked()` (L223-227) and `onDeleteAccountClicked()` immediately re-invoke `authRepository.signInAnonymously()`, preventing `currentUser` from reaching `null` (which `AppNavHost` checks for routing back to Login). `FirebaseAuthRepository.deleteAccount()` (L119-130) deletes only `/users/{uid}` doc (leaving `sessions`, `tasks`, `settings`, `friends`, RTDB presence, hosted rooms, and leaderboard entries orphaned) and does not surface `FirebaseAuthRecentLoginRequiredException`.
- **Root cause:** Automatic anonymous re-login baked into `ProfileViewModel` lifecycle coupled with incomplete deletion cleanup and missing local state wipe.
- **Potential impact:** Users cannot actually log out or switch accounts cleanly; deleted accounts retain orphaned PII/data in subcollections and RTDB; silent error handling hides re-authentication requirement (`ERROR_REQUIRES_RECENT_LOGIN`).
- **Recommended solution:** Remove `signInAnonymously()` calls from `ProfileViewModel.init`, `onSignOutClicked()`, and `onDeleteAccountClicked()`; cancel pending WorkManager syncs, clear Room user tables/account DataStore keys, clear RTDB presence on sign-out/delete; handle `FirebaseAuthRecentLoginRequiredException` with an explicit re-auth prompt; delete user subcollections (or trigger Cloud Function cascade delete).
- **Implemented solution:** Pending approval.
- **Regression test:** Unit tests on `ProfileViewModel` & `FirebaseAuthRepository` verifying `currentUser == null` after sign-out/delete, local DB/DataStore wipe, and `FirebaseAuthRecentLoginRequiredException` propagation.
- **Verification result:** Confirmed by code inspection.
- **Current status:** `Confirmed`

---

#### SEC-04 — Cross-Account Local Data Leak & Background Listener Violation (`OfflineTaskRepository`)
- **Finding ID:** `SEC-04`
- **Vulnerability name:** Broken Access Control / Cross-Account Data Leakage
- **Severity:** Critical
- **Applicability:** Applicable
- **Affected feature:** Tasks & Cloud Sync (`:core:data`)
- **File path:** `core/data/src/main/kotlin/com/focusflow/core/data/repository/OfflineTaskRepository.kt`, `core/data/src/main/kotlin/com/focusflow/core/data/local/dao/*`
- **Line number:** `OfflineTaskRepository.kt` L39-53, L167-234
- **Evidence:** `@Singleton OfflineTaskRepository.init` binds a permanent `auth.addAuthStateListener` + Firestore `addSnapshotListener` regardless of screen visibility (violating `AGENTS.md`: "Firestore listeners only while a screen is visible"). When auth UID changes (user A logs out or switches to user B), Room DB is never cleared and `OfflineTaskRepository` batch-uploads all local Room `tasks` into `newUid`'s Firestore collection. Room entities (`TaskEntity`, `FocusSessionEntity`, etc.) lack `userId` isolation or sign-out purge.
- **Root cause:** Single-tenant Room database paired with eager singleton Firestore push on auth transitions.
- **Potential impact:** Switching Google/guest accounts leaks User A's tasks, focus sessions, and usage statistics into User B's UI and overwrites/pollutes User B's Firestore account.
- **Recommended solution:** Clear all user-scoped Room tables (`tasks`, `focus_sessions`, `block_rules`, `block_schedules`, `app_limits`, `user_essential_apps`, `friends`, `focus_rooms`, `leaderboard_entries`) and account DataStore prefs on sign-out / UID change (with prompt/migration only when linking guest -> Google same-device upgrade via Firebase `linkWithCredential`), move Firestore task sync into WorkManager / lifecycle-aware flow, and remove permanent singleton `addSnapshotListener`.
- **Implemented solution:** Pending approval.
- **Regression test:** Multi-account switch test in `OfflineTaskRepositoryTest` and `FirebaseAuthRepositoryTest` verifying zero tasks/sessions leak from User A to User B.
- **Verification result:** Confirmed by code inspection.
- **Current status:** `Confirmed`

---

### HIGH SEVERITY FINDINGS

#### SEC-05 — Google Sign-In OAuth Misconfiguration & Empty Release Signing Config
- **Finding ID:** `SEC-05`
- **Vulnerability name:** OAuth / Release Configuration Misconfiguration
- **Severity:** High
- **Applicability:** Applicable
- **Affected feature:** Google Sign-In (`:feature:home`) & Release Signing (`:app`)
- **File path:** `.env`, `app/google-services.json`, `app/build.gradle.kts`, `feature/home/src/main/kotlin/com/focusflow/feature/home/login/GoogleAuthHelper.kt`
- **Line number:** `app/google-services.json` (`oauth_count=0`); `.env` (`FIREBASE_WEB_CLIENT_ID` len=0, `KEYSTORE_*` len=0)
- **Evidence:** Direct inspection showed `app/google-services.json` contains `oauth_count=0` (`other_platform_oauth_client: []`) for both `com.focusflow.app` and `com.focusflow.app.debug`, and `.env` has `len=0` for `FIREBASE_WEB_CLIENT_ID`, `FIREBASE_APP_CHECK_DEBUG_TOKEN`, `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Release build emits `app-release-unsigned.apk`.
- **Root cause:** Firebase project (`focusflow-5fda3`) lacks registered Android SHA-1/SHA-256 & Web OAuth client configuration in `google-services.json`/`.env`, and release keystore credentials are unset.
- **Potential impact:** Google Sign-In fails on physical/emulator devices (`default_web_client_id` / `FIREBASE_WEB_CLIENT_ID` empty), and Play Store / signed release APKs/AABs cannot be produced.
- **Recommended solution:** Owner must configure Firebase SHA-1/SHA-256 fingerprints, download updated `google-services.json` (with Web OAuth client ID in `.env` locally, never committed), and configure release keystore in local/CI secrets (without printing or committing keys). Add explicit error feedback in `GoogleAuthHelper`/`LoginViewModel` when `WEB_CLIENT_ID` is blank instead of opaque SDK failure.
- **Implemented solution:** Pending owner configuration / approval for error-guard code.
- **Regression test:** Unit test verifying `GoogleAuthHelper`/`LoginViewModel` fails gracefully with user-friendly message when Web Client ID is unconfigured.
- **Verification result:** Confirmed via `task-260` config check and `app-release-unsigned.apk` output.
- **Current status:** `Confirmed`

---

#### SEC-06 — Play Policy & Privacy Risk: Banned `QUERY_ALL_PACKAGES` Permission & Lint Build Failure
- **Finding ID:** `SEC-06`
- **Vulnerability name:** Excessive Android Permission (`QUERY_ALL_PACKAGES`)
- **Severity:** High
- **Applicability:** Applicable
- **Affected feature:** Installed App Picker & Manifest Security (`:app`, `:core:data`)
- **File path:** `app/src/main/AndroidManifest.xml`, `core/data/src/main/kotlin/com/focusflow/core/data/repository/AndroidAppListRepository.kt`
- **Line number:** `app/src/main/AndroidManifest.xml` L11 (`QUERY_ALL_PACKAGES`)
- **Evidence:** `:app:lintDebug` failed with Error `[QueryAllPackagesPermission]` on `app/src/main/AndroidManifest.xml:11`. Merged debug & release manifests both include `QUERY_ALL_PACKAGES`, even though `AndroidAppListRepository` only queries launcher apps (`Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)`).
- **Root cause:** Over-privileged manifest declaration where `<queries>` intent declaration suffices for API 30+ launcher package visibility.
- **Potential impact:** Fails Android Lint build gate and causes near-certain Google Play Store policy rejection unless eligible for narrow exemption, while unnecessarily exposing every system/non-launcher package.
- **Recommended solution:** Replace `<uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" />` with a narrow `<queries><intent><action android:name="android.intent.action.MAIN" /><category android:name="android.intent.category.LAUNCHER" /></intent></queries>` plus explicit telecom/dialer/browser intents needed by `SafeListPolicy`. Verify `AndroidAppListRepository` continues listing all launcher apps cleanly on API 30–36.
- **Implemented solution:** Pending approval.
- **Regression test:** Lint verification (`:app:lintDebug` error-free) and `AndroidAppListRepository` unit/device test with launcher query.
- **Verification result:** Confirmed via `:app:lintDebug` failure (`EXIT_LINT=1`) and release merged manifest inspection.
- **Current status:** `Confirmed`

---

#### SEC-07 — `SafeListPolicy` Package Prefix Bypass & Missing Safe-List Consistency
- **Finding ID:** `SEC-07`
- **Vulnerability name:** Safe-List Bypass via Prefix Matching & Incomplete Accessibility Signals
- **Severity:** High
- **Applicability:** Applicable
- **Affected feature:** Blocking Engine Safe List & Accessibility Service (`:core:domain`, `:app`)
- **File path:** `core/domain/src/main/kotlin/com/focusflow/core/domain/safelist/SafeListPolicy.kt`, `app/src/main/kotlin/com/focusflow/app/system/accessibility/FocusAccessibilityService.kt`
- **Line number:** `SafeListPolicy.kt` L41-54; `FocusAccessibilityService.kt` L121-165
- **Evidence:** `SafeListPolicy.isSafeListed` checks `if (packageName.startsWith(OWN_PACKAGE_NAME)) return true` (`OWN_PACKAGE_NAME = "com.focusflow"`). Separately, `FocusAccessibilityService` feeds `BlockingSignals` to `BlockingRulesEngine` omitting `userEssentials`, `emergencyPass`, `isDefaultLauncher`, and `isDefaultDialer`.
- **Root cause:** Broad prefix match instead of exact package match (or exact `com.focusflow.app` / `com.focusflow.app.debug` match), and divergent signal assembly between `ForegroundAppDetector` and `FocusAccessibilityService`.
- **Potential impact:** Any unrelated or malicious third-party app with package ID `com.focusflow.games` bypasses all app blocking & Strict Mode; conversely, Accessibility path risks evaluating incomplete safe-list/emergency-pass state.
- **Recommended solution:** Inject or configure exact own package name (`context.packageName`, matching `"com.focusflow.app"` or `"com.focusflow.app.debug"`, never arbitrary `startsWith`), unify `BlockingSignals` construction into a shared domain/data coordinator, and add comprehensive unit tests covering every safe-list & priority combination (`AGENTS.md` requirement).
- **Implemented solution:** Pending approval.
- **Regression test:** Unit tests in `BlockingRulesEngineTest` / `SafeListPolicyTest` verifying `"com.focusflow.evil"` is NOT safe-listed while own package & user essentials / dialer / emergency / settings / launcher are never blocked.
- **Verification result:** Confirmed by code inspection.
- **Current status:** `Confirmed`

---

#### SEC-08 — Hardcoded `isAccessibilityEnabled = true` Bypasses Play-Mandated Prominent Disclosure
- **Finding ID:** `SEC-08`
- **Vulnerability name:** Accessibility Compliance & Privacy Consent Bypass
- **Severity:** High
- **Applicability:** Applicable
- **Affected feature:** Limits / Shorts Blocking / YouTube Study Mode / Accessibility Consent (`:feature:limits`, `:app`, `:core:data`)
- **File path:** `feature/limits/src/main/kotlin/com/focusflow/feature/limits/LimitsViewModel.kt`, `app/src/main/kotlin/com/focusflow/app/system/permission/AndroidPermissionChecker.kt`
- **Line number:** `LimitsViewModel.kt` L115; `AndroidPermissionChecker.kt` (component name string)
- **Evidence:** `LimitsViewModel.kt` L115 sets `isAccessibilityEnabled = true, // Detected dynamically by PermissionChecker`. Additionally, `AndroidPermissionChecker.createSettingIntent(ACCESSIBILITY)` constructs an invalid component string `"/.system.accessibility.FocusAccessibilityService"`, no persisted disclosure consent flag exists, and Android 15+ Advanced Protection Mode (`Settings.Secure` / `AccessibilityManager` restrictions) is unchecked. `FocusAccessibilityService` also filters raw screen text/desc substrings (`"shorts"`, `"reels"`), causing false positives and touching arbitrary UI node text.
- **Root cause:** Placeholder boolean left in `LimitsViewModel` instead of subscribing to `PermissionHealthRepository`; malformed intent component; view-id selectors omitted from Remote Config.
- **Potential impact:** Google Play Accessibility API policy violation (prominent disclosure skipped when user toggles Shorts/Reels/Study Mode), broken deep-link to Accessibility settings on some OEMs, and accidental exit triggers on unrelated UI text containing `"shorts"`/`"reels"`.
- **Recommended solution:** Observe real `PermissionHealthRepository` accessibility state in `LimitsViewModel`; persist explicit prominent-disclosure acceptance timestamp/boolean in `UserPreferencesRepository` before opening Accessibility settings; fix component name to `ComponentName(context, FocusAccessibilityService::class.java).flattenToString()`; wire `FirebaseRemoteConfig` + kill switch for strict view-ID/node selectors (with bounded text checks only when view-IDs match YouTube/Instagram).
- **Implemented solution:** Pending approval.
- **Regression test:** `LimitsViewModelTest` covering `isAccessibilityEnabled = false` showing `AccessibilityDisclosureDialog`, consent persistence, and `AndroidPermissionChecker` intent test.
- **Verification result:** Confirmed by code inspection.
- **Current status:** `Confirmed`

---

#### SEC-09 — JSON Injection in User Data Export (`FirestoreSyncRepository`)
- **Finding ID:** `SEC-09`
- **Vulnerability name:** Improper Output Neutralization / JSON Injection
- **Severity:** High
- **Applicability:** Applicable
- **Affected feature:** Data Export (`:core:data`, `:feature:profile`)
- **File path:** `core/data/src/main/kotlin/com/focusflow/core/data/sync/FirestoreSyncRepository.kt`
- **Line number:** `FirestoreSyncRepository.kt` L134-165
- **Evidence:** `exportUserDataJson()` builds JSON via raw string interpolation containing user-controlled `t.title` and `t.name` inside double-quoted JSON literals without escaping quotes, backslashes, or newlines.
- **Root cause:** Manual string template concatenation instead of `kotlinx.serialization.json.Json` (already on classpath via `kotlin.plugin.serialization`).
- **Potential impact:** Malformed or crafted task titles (`"`, `\`, `\n`, JSON payloads) corrupt exported JSON documents or inject arbitrary JSON keys into portability exports.
- **Recommended solution:** Define `@Serializable` export DTOs and serialize with `kotlinx.serialization.json.Json { prettyPrint = true }`.
- **Implemented solution:** Pending approval.
- **Regression test:** Unit test passing quotes, backslashes, newlines, and JSON-injection payloads in task titles/tags and asserting valid round-trip JSON parsing.
- **Verification result:** Confirmed by code inspection.
- **Current status:** `Confirmed`

---

#### SEC-10 — Missing Firebase Realtime Database Rules (`database.rules.json`) & Unvalidated Client Presence Writes
- **Finding ID:** `SEC-10`
- **Vulnerability name:** Missing Backend Authorization Rules (Firebase RTDB)
- **Severity:** High (Unverified remote config / Confirmed repo gap)
- **Applicability:** Applicable
- **Affected feature:** Live Room & Friend Presence (`:core:data`, `:feature:rooms`)
- **File path:** `firebase` config root (missing `database.rules.json`), `core/data/src/main/kotlin/com/focusflow/core/data/social/FirebasePresenceRepository.kt`
- **Line number:** `FirebasePresenceRepository.kt` L39, L108 (`task-260`)
- **Evidence:** Repo contains `firestore.rules` but NO `database.rules.json` for Firebase Realtime Database used by `FirebasePresenceRepository` (`presence/{uid}`, `room_presence/{roomId}/{uid}`). `FirebasePresenceRepository` writes client `System.currentTimeMillis()`.
- **Root cause:** RTDB security rules are not version-controlled or tested alongside `firestore.rules`.
- **Potential impact:** If deployed RTDB defaults remain permissive or misconfigured in Firebase project `focusflow-5fda3`, any user could spoof/overwrite other users' presence or room participant state. (Actual live RTDB rules in cloud project `focusflow-5fda3` are external/`Unverified`.)
- **Recommended solution:** Author least-privilege `database.rules.json` in repo restricting writes to `auth.uid === $uid`, requiring server timestamp (`ServerValue.TIMESTAMP`), and bounding payload fields/sizes; verify live RTDB rules in Firebase Console / Emulator.
- **Implemented solution:** Pending approval.
- **Regression test:** Firebase Emulator RTDB rules check (if emulator available) & unit tests on `FirebasePresenceRepository` using `ServerValue.TIMESTAMP` / `Clock`.
- **Verification result:** Repo gap `Confirmed`; live cloud RTDB rules `Unverified`.
- **Current status:** `Confirmed`

---

### MEDIUM SEVERITY FINDINGS

#### SEC-11 — Negative Quantities, Corrupted Inputs & Missing Range Validation
- **Finding ID:** `SEC-11`
- **Vulnerability name:** Improper Input Validation / Negative Duration & Bounds Exploits
- **Severity:** Medium
- **Applicability:** Applicable
- **Affected feature:** App Limits, Block Schedules, Focus Timer, Focus Rooms, Tasks (`:core:domain`, `:core:data`, `:feature:*`)
- **File path:** `core/domain/src/main/kotlin/com/focusflow/core/domain/blocking/model/DailyAppLimit.kt`, `core/domain/src/main/kotlin/com/focusflow/core/domain/blocking/model/BlockSchedule.kt`, `core/domain/src/main/kotlin/com/focusflow/core/domain/social/model/FocusRoom.kt`, `core/domain/src/main/kotlin/com/focusflow/core/domain/model/FocusTask.kt`
- **Line number:** `DailyAppLimit.kt` L6-14; `BlockSchedule.kt` L26-36; `FocusRoom.kt` L3-14; `FocusTask.kt` L34 (`task-56.log`)
- **Evidence:** Domain models and repository setters accept negative/zero or absurdly large values (`targetDurationMinutes <= 0` or `> 480`, negative `dailyTimeLimitMs` / `dailyLaunchLimit`, `startMinuteOfDay`/`endMinuteOfDay` outside `0..1439`, empty/huge task titles/estimates). `BlockSchedule.isActiveAt` also fails midnight-crossing day calculations (`!daysOfWeek.contains(dayOfWeek)` evaluated before checking yesterday's wrap).
- **Root cause:** Missing domain `init`/`require` or validation Result wrappers across ViewModels & Repositories.
- **Potential impact:** Invalid UI renders (`-5m`), failed schedules across midnight, integer overflow/DoS with extreme durations, and invalid Firestore room writes.
- **Recommended solution:** Enforce explicit bounded domain validation (`require`/sanitized validation Result) for durations (`1..240` or `1..480` min), positive limits (`> 0`), minute-of-day (`0..1439`), trimmed bounded strings (`name <= 60`, `title <= 200`), and fix `BlockSchedule.isActiveAt` cross-midnight day calculation.
- **Implemented solution:** Pending approval.
- **Regression test:** Unit tests for negative/zero/max-int durations, invalid schedules, midnight wraparound schedules, and oversized task/room names.
- **Verification result:** Confirmed by inspection of domain models & tests.
- **Current status:** `Confirmed`

---

#### SEC-12 — Sensitive Package-Usage Logging in `ForegroundAppDetector` (`Log.d`)
- **Finding ID:** `SEC-12`
- **Vulnerability name:** Sensitive Information Exposure in System Logs (Logcat)
- **Severity:** Medium
- **Applicability:** Applicable
- **Affected feature:** Foreground App Detector & Blocker (`:app`)
- **File path:** `app/src/main/kotlin/com/focusflow/app/system/blocking/ForegroundAppDetector.kt`, `app/src/main/kotlin/com/focusflow/app/system/blocking/BlockerOverlayManager.kt`
- **Line number:** `ForegroundAppDetector.kt` L60, L74, L85, L93, L141, L204; `BlockerOverlayManager.kt` L149, L153 (`task-260`)
- **Evidence:** `ForegroundAppDetector.kt:141` logs `Log.d(TAG, "Package: $foregroundPackage -> Decision: $decision (session=${session?.state}, strict=$isStrictFocusMode, rule=$blockRule)")` every polling cycle (`800ms`). `AGENTS.md` and `DATA_SAFETY_MAPPING.md` prohibit logging app usage or user behavior; R8 does not automatically strip `Log.d`/`Log.w` unless configured via `-assumenosideeffects` or BuildConfig guard.
- **Root cause:** Unconditional `android.util.Log.d` calls in production code path without `BuildConfig.DEBUG` guard or ProGuard `-assumenosideeffects`.
- **Potential impact:** Continuous leakage of user's active third-party package names and blocking configuration to device logcat readable via ADB/bugreports and unnecessary allocation churn.
- **Recommended solution:** Remove foreground package names/rules from logs entirely (or guard sanitized debug-only diagnostics with `BuildConfig.DEBUG` without package names) and add `-assumenosideeffects class android.util.Log` rules in `app/proguard-rules.pro` for release.
- **Implemented solution:** Pending approval.
- **Regression test:** Grep / ProGuard / lint check ensuring zero `Log.d`/`Log.v`/`Log.i` of package names, tokens, or PII in release code.
- **Verification result:** Confirmed via `task-260` source scan.
- **Current status:** `Confirmed`

---

#### SEC-13 — Dependency Hygiene & Transitive Permission Bloat (`biometric`, `AD_ID`, RC Credential Library)
- **Finding ID:** `SEC-13`
- **Vulnerability name:** Dependency Vulnerabilities / Unused Transitive Permissions
- **Severity:** Medium
- **Applicability:** Applicable
- **Affected feature:** Dependencies & Release Merged Manifest (`:app`, `gradle/libs.versions.toml`)
- **File path:** `gradle/libs.versions.toml`, `app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml`, `app/build/outputs/logs/manifest-merger-release-report.txt`
- **Line number:** `libs.versions.toml` L28 (`credentials = "1.5.0-rc01"`); Release merged manifest L24-25 (`USE_BIOMETRIC`/`USE_FINGERPRINT`), L28-30 (`AD_ID`/`ACCESS_ADSERVICES_*`)
- **Evidence:** Release merged manifest includes `USE_BIOMETRIC` and `USE_FINGERPRINT` from `androidx.biometric:biometric:1.1.0` even though FocusFlow has no biometric UI, plus `AD_ID` / `ACCESS_ADSERVICES_ATTRIBUTION` / `ACCESS_ADSERVICES_AD_ID` from `play-services-measurement-api` (Firebase Analytics) without corresponding AdServices/AD_ID declaration or opt-out verified in `DATA_SAFETY_MAPPING.md`. Also `androidx.credentials:credentials*:1.5.0-rc01` is a release candidate (stable `1.6.0` available per Lint), and AGP/Compose/Firebase have newer patch/minor releases.
- **Root cause:** Dependency library inclusions + missing `tools:node="remove"` or Analytics `google_analytics_adid_collection_enabled` manifest metadata.
- **Potential impact:** Pre-release library stability risk (`rc01`), Play Data Safety / Advertising ID declaration mismatch if `AD_ID` stays merged when unused, and unjustified biometric permissions alarming users.
- **Recommended solution:** Upgrade `credentials` to stable (`1.5.0`/`1.6.0`), trace why `androidx.biometric:1.1.0` is declared/pulled (`app:dependencies`) and remove or strip unused biometric dependency/permissions, disable Advertising ID / AdServices collection if FocusFlow runs zero ads (`meta-data google_analytics_adid_collection_enabled=false` + `tools:node="remove"` on `AD_ID`/`ACCESS_ADSERVICES_*` per Firebase docs), and verify Play Data Safety consistency.
- **Implemented solution:** Pending approval.
- **Regression test:** Inspect regenerated `merged_manifest/release/AndroidManifest.xml` confirming unwanted permissions removed and builds/tests green.
- **Verification result:** Confirmed via `manifest-merger-release-report.txt` and `lint-results-debug.txt`.
- **Current status:** `Confirmed`

---

#### SEC-14 — Destructive Room Migration Fallback & Unexported Database Schema
- **Finding ID:** `SEC-14`
- **Vulnerability name:** Data Loss / Security Misconfiguration (Room Database Migrations)
- **Severity:** Medium
- **Applicability:** Applicable
- **Affected feature:** Local Persistence (`:core:data`)
- **File path:** `core/data/src/main/kotlin/com/focusflow/core/data/di/DataModule.kt`, `core/data/src/main/kotlin/com/focusflow/core/data/local/FocusFlowDatabase.kt`
- **Line number:** `DataModule.kt` L146; `FocusFlowDatabase` (`version = 6`, `exportSchema = false`)
- **Evidence:** `DataModule.kt:146` calls deprecated `.fallbackToDestructiveMigration()` (`task-260` & `task-408.log`), and `FocusFlowDatabase` sets `exportSchema = false` with zero schema files (`task-356.log` `ROOM SCHEMAS DIR` empty).
- **Root cause:** Quick prototyping setup retained without proper Room `Migration` objects or KSP schema export.
- **Potential impact:** Any future schema bump silently erases all users' focus history, tasks, block rules, schedules, limits, and essential apps without backup (violating §3 Rule 13 and §29).
- **Recommended solution:** Remove `.fallbackToDestructiveMigration()`, set `exportSchema = true` with KSP `room.schemaLocation` configured in `core/data/build.gradle.kts`, generate baseline v6 schema JSON, write explicit tested `Migration(6, 7)` (for user/index/state additions), and add Room `MigrationTestHelper` instrumentation/Robolectric tests.
- **Implemented solution:** Pending approval.
- **Regression test:** Automated migration test upgrading v6 -> v7 verifying zero data loss across all tables.
- **Verification result:** Confirmed via `task-260`, `task-408.log`, and `task-356.log`.
- **Current status:** `Confirmed`

---

#### SEC-15 — Backup / Data Extraction Rules Template Defaults & Dynamic Broadcast Receiver Export
- **Finding ID:** `SEC-15`
- **Vulnerability name:** Android Backup Configuration & Receiver Export Exposure
- **Severity:** Medium
- **Applicability:** Applicable
- **Affected feature:** App Backup Rules & Screen State Monitoring (`:app`)
- **File path:** `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`, `app/src/main/kotlin/com/focusflow/app/system/blocking/ScreenStateReceiver.kt`
- **Line number:** `AndroidManifest.xml` L24 (`allowBackup="false"`); `ScreenStateReceiver.kt` L43 (`context.registerReceiver(receiver, filter)`)
- **Evidence:** `AndroidManifest.xml` sets `android:allowBackup="false"` (enforced on API <31, ignored on Android 12+/API 31+ in favor of `android:dataExtractionRules`). Both `backup_rules.xml` and `data_extraction_rules.xml` remain default template TODOs rather than explicit `<cloud-backup>`/`<device-transfer>` `<exclude>` rules protecting auth/account prefs and usage DB. `ScreenStateReceiver.kt:43` calls two-arg `context.registerReceiver` without `ContextCompat.registerReceiver(..., ContextCompat.RECEIVER_NOT_EXPORTED)`. Also sets `isScreenInteractive = true` on `ACTION_SCREEN_ON` even when keyguard is still locked (`KeyguardManager.isKeyguardLocked` ignored).
- **Root cause:** Unfinished Android 12+ extraction rules and pre-Android-14 receiver registration call.
- **Potential impact:** Sensitive usage/session/blocking records or tokens may be extracted via Android 12+ cloud/D2D backups unexpectedly, and third-party apps could observe or behave inconsistently with dynamic receiver registration flags while monitoring wastes CPU behind lock screen.
- **Recommended solution:** Configure `data_extraction_rules.xml` and `backup_rules.xml` explicitly (`<exclude domain="sharedpref" .../>`, `<exclude domain="database" .../>` or clear documented scope matching Privacy Policy), register `ScreenStateReceiver` with `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)`, and gate monitoring on interactive **unlocked** state (`PowerManager.isInteractive && !KeyguardManager.isKeyguardLocked` + `ACTION_USER_PRESENT`).
- **Implemented solution:** Pending approval.
- **Regression test:** Unit/Robolectric test for `ScreenStateReceiver` lockscreen/unlocked transitions and manifest/XML verification.
- **Verification result:** Confirmed via `task-260`, merged manifest, and `Key Findings`.
- **Current status:** `Confirmed`

---

### LOW / INFORMATIONAL & FUNCTIONAL / PERFORMANCE FINDINGS

#### SEC-16 — Hardcoded Identity / Mock Data Fallbacks in Production Paths
- **Finding ID:** `SEC-16`
- **Vulnerability name:** Mock Data / Fabricated Metrics in Production Code
- **Severity:** Medium (Functional & Integrity Defect)
- **Applicability:** Applicable
- **Affected feature:** Leaderboards, Friends, Profile, Blocker Overlay (`:core:data`, `:feature:profile`, `:app`)
- **File path:** `core/data/src/main/kotlin/com/focusflow/core/data/social/FirestoreLeaderboardRepository.kt`, `core/data/src/main/kotlin/com/focusflow/core/data/social/FirestoreFriendsRepository.kt`, `app/src/main/kotlin/com/focusflow/app/system/blocking/BlockerOverlayManager.kt`, `feature/profile/src/main/kotlin/com/focusflow/feature/profile/ProfileScreen.kt`
- **Line number:** `FirestoreLeaderboardRepository.kt` L47, L130-180; `BlockerOverlayManager.kt` L666; `ProfileScreen.kt` L237
- **Evidence:** `FirestoreLeaderboardRepository.seedDefaultLeaderboard()` injects fake entries (`starter_1`, `starter_2`, `starter_4`, fake `840m` / `1680 XP`). `FirestoreFriendsRepository.sendFriendRequest()` creates a fake local friend `user_$normalizedCode` when Firestore lookup returns empty. `BlockerOverlayManager.kt:666` renders hardcoded `"18:42"` when `remainingDurationMs <= 0`. `ProfileScreen.kt:237` displays hardcoded `"Atul Bhagwat"` when displayName is blank, and `ProfileViewModel.onUpdateDisplayName` never persists edits.
- **Root cause:** Prototyping placeholders left in repository/UI fallbacks (violates §3 Rule 8 "Do not use mock data as a replacement for real functionality").
- **Potential impact:** Users see fabricated friends, fake leaderboard standings, hardcoded developer name (`"Atul Bhagwat"`), and false timer countdowns (`"18:42"`).
- **Recommended solution:** Remove `seedDefaultLeaderboard()`, remove fake `user_$normalizedCode` creation (return real error when invite code is not found / resolve via Cloud Function), replace `"18:42"` with empty/rule-reason label when session duration isn't applicable, replace `"Atul Bhagwat"` with `AccountHeaderCard`'s proper localized resource fallback, and persist displayName via Firebase Auth `updateProfile` + `/users/{uid}`.
- **Implemented solution:** Pending approval.
- **Regression test:** Unit tests ensuring empty remote leaderboard shows honest empty state (zero seeded entries) and missing invite codes return error.
- **Verification result:** Confirmed via `Key Findings` and code inspection.
- **Current status:** `Confirmed`

---

#### SEC-17 — Unencrypted/Shared Room Entities & Missing Scheme Checks on External Image URLs
- **Finding ID:** `SEC-17`
- **Vulnerability name:** Data Hygiene / URL Validation
- **Severity:** Low
- **Applicability:** Applicable
- **Affected feature:** Local Data Storage, User/Channel Thumbnails (`:core:data`, `:feature:*`)
- **File path:** `core/data/src/main/kotlin/com/focusflow/core/data/local/entity/*`, `core/data/src/main/kotlin/com/focusflow/core/data/repository/OfflineUserPreferencesRepository.kt`
- **Line number:** File-level
- **Evidence:** All Room entities and DataStore preferences are stored unencrypted (per §9, ordinary productivity/usage records do not mandate SQLCipher if properly protected inside app-private storage, excluded from backups, and cleared on sign-out). However, because `UserAccount.photoUrl` and `StudyChannel.thumbnailUrl` pass to UI / strings from remote/Firestore sources, `https://` scheme validation is not enforced consistently (`SEC-17` URL check).
- **Root cause:** Missing URI scheme allowlist (`https`) for remote URLs before network image fetching or rendering.
- **Potential impact:** Low risk via Coil (Coil only handles `http`/`https`/`content`/`file`), unless `http://` or non-HTTPS remote URLs are stored and requested. Note: `network_security_config.xml` already restricts cleartext traffic cleanly.
- **Recommended solution:** Validate `https://` URLs cleanly at domain/mapper boundary when storing/reading remote image URLs; keep SQLite unencrypted in app-private storage (zero key-management fragility) with full backup exclusion and logout purge.
- **Implemented solution:** Pending approval.
- **Regression test:** Mapper unit tests rejecting `http://`, `file://`, `javascript:` on remote `thumbnailUrl`/`photoUrl`.
- **Verification result:** Confirmed by inspection.
- **Current status:** `Confirmed`

---

#### SEC-18 — Unused Permissions / Redundant XML / Lint Warnings (`BatteryLife`, `InlinedApi`, `UnusedResources`)
- **Finding ID:** `SEC-18`
- **Vulnerability name:** Security & Manifest Hygiene / Lint Failures
- **Severity:** Low
- **Applicability:** Applicable
- **Affected feature:** Manifest, Permissions, Resources (`:app`)
- **File path:** `app/src/main/AndroidManifest.xml`, `app/src/main/kotlin/com/focusflow/app/system/permission/AndroidPermissionChecker.kt`, `app/src/main/kotlin/com/focusflow/app/system/blocking/ForegroundAppDetector.kt`, `app/src/main/res/*`
- **Line number:** `AndroidPermissionChecker.kt` L62, L73; `ForegroundAppDetector.kt` L206; `app/src/main/res/values/strings.xml` L10-64
- **Evidence:** `:app:lintDebug` reports 99 warnings including `[BatteryLife]` on `Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `[ObsoleteSdkInt]` checks (`>= Build.VERSION_CODES.O` when `minSdk = 26`), 5 `[UnusedResources]` images (`bg_home_screen.png`, `bg_onboarding_01/04/05.png`) alongside unreferenced `res/drawable/images/*.png` duplicates, 38+ unused strings in `app/res/values/strings.xml`, `[IconXmlAndPng]` overlap, and `[InlinedApi]` on `UsageEvents.Event.ACTIVITY_RESUMED` (API 29 on `minSdk 26`).
- **Root cause:** Dead assets/strings from earlier iterations and direct use of `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (Play policy restricted unless eligible exemption; `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` is standard/safer).
- **Potential impact:** Play Store review friction for `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, inflated APK size (`38.78 MB` debug), and potential Android 8.0/8.1 (API 26–28) bytecode/constant issues on `ACTIVITY_RESUMED`.
- **Recommended solution:** Guard `UsageEvents.Event.ACTIVITY_RESUMED` with `Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q`; replace direct `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` intent with `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` (removing `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` from manifest if not core-exempt per Play policy, updating `OEM` guidance UI cleanly); remove unused `res/drawable/images/*`, duplicate PNGs, and unused strings; clean obsolete `Build.VERSION_CODES.O` checks.
- **Implemented solution:** Pending approval.
- **Regression test:** `:app:lintDebug` passes with 0 errors and verified APK size reduction.
- **Verification result:** Confirmed via `lint-results-debug.txt`.
- **Current status:** `Confirmed`

---

### CRITICAL / HIGH FOCUSFLOW FUNCTIONAL, ARCHITECTURE & PERFORMANCE FINDINGS

#### FUNC-01 — Focus Timer Uses Wall Clock Instead of Monotonic Clock, Has 3 Competing Tickers, No Reboot Recovery, and Writes DB/WorkManager Every Second
- **Finding ID:** `FUNC-01`
- **Vulnerability name:** Timer Drift, Clock Manipulation Exploit, Race Condition & Battery Drain (§13, §15, §26, §28)
- **Severity:** High
- **Applicability:** Applicable
- **Affected feature:** Focus Timer, Stopwatch, Foreground Service, Task Progress (`:core:common`, `:core:data`, `:app`, `:feature:timer`, `:feature:home`)
- **File path:** `core/common/src/main/kotlin/com/focusflow/core/common/time/Clock.kt`, `core/data/src/main/kotlin/com/focusflow/core/data/repository/OfflineFocusSessionRepository.kt`, `app/src/main/kotlin/com/focusflow/app/system/service/FocusSessionService.kt`, `feature/timer/src/main/kotlin/com/focusflow/feature/timer/TimerViewModel.kt`, `feature/home/src/main/kotlin/com/focusflow/feature/home/HomeViewModel.kt`, `core/data/src/main/kotlin/com/focusflow/core/data/local/dao/FocusSessionDao.kt`
- **Line number:** `Clock.kt` L6, L21 (`task-260`); `HomeViewModelTest.kt:253` (`step 511`); File-level in `FocusSessionService`, `TimerViewModel`, `OfflineFocusSessionRepository`
- **Evidence:**
  1. `Clock.now()` exposes `System.currentTimeMillis()` (mutable wall clock), and 15+ files call `System.currentTimeMillis()` directly (`task-260`). Changing device time completes countdowns prematurely or produces negative durations. No monotonic `elapsedRealtime()` tracking or `BOOT_COMPLETED`/`TIME_CHANGED` recovery exists.
  2. `FocusSessionService`, `TimerViewModel`, and `HomeViewModel` all run independent 1000ms ticker coroutines racing to call `completeSession()` -> if `FocusSessionService` completes first, UI `CelebrationDialog` is missed; `OfflineFocusSessionRepository.startSession()` doesn't transactionally close existing `RUNNING` rows; `completeSession()`/`abortSession()` lack `Mutex`/transactional single-completion guard.
  3. `FocusSessionService.handleActiveSession()` launches an uncancelled `serviceScope.launch` inside `collectLatest`, and `ACTION_STOP` calls `completeSession()` instead of aborting early stop!
  4. `TimerViewModel` triggers Room + `WorkManager.enqueueSync()` + Firestore updates every 1s to update active task progress (`recordFocusProgress`)!
  5. `HomeViewModel`'s infinite ticker inside `viewModelScope` causes `HomeViewModelTest.pauseFocus_and_resumeFocus_updatesSessionStateCorrectly` to hang forever in `runTest` `advanceUntilIdle()`.
- **Root cause:** Lack of a single monotonic-clock elapsed-time source of truth in `:core:data`, non-atomic DAO transitions, UI-side duplicate completion loops, and unbounded `viewModelScope` infinite loops in `HomeViewModel`.
- **Potential impact:** Earned XP/completion count corruption, missed celebrations, abandoned sessions counted as completed (`FocusSessionDao` counts `ABORTED` sessions!), heavy battery/disk churn from 1Hz sync/DB writes, and broken `:feature:home` unit test CI.
- **Recommended solution:** Add monotonic `elapsedRealtime()` to `Clock` + persist `(startElapsedMs, pausedAccumulatedMs, startedWallMs, targetDurationMs, bootCount/anchor)` in `FocusSessionEntity`; make `OfflineFocusSessionRepository` (`FocusSessionDao` `@Transaction`) the SINGLE authoritative state transition engine using a `Mutex` (starting closes/rejects stale sessions, completion is strictly idempotent); run ONLY ONE session countdown completion driver in `FocusSessionService` (ViewModels observe repository state & compute remaining time for display only, using lifecycle-aware ticker Flows that do NOT block `runTest` when `SharingStarted.WhileSubscribed`); fix `ACTION_STOP` to abort when early vs complete when elapsed; batch task focus progress on pause/complete/every 60s instead of 1Hz; add `BOOT_COMPLETED` / `TIME_CHANGED` receivers to reconcile active sessions after reboot/clock jump; fix `FocusSessionDao` queries to filter `state = 'COMPLETED'`.
- **Implemented solution:** Pending approval.
- **Regression test:** Unit tests covering countdown drift, pause/resume, clock jump immunity, reboot reconciliation, single completion under race, and non-hanging `HomeViewModelTest`.
- **Verification result:** Confirmed by code inspection & `jstack` proof (`step 511`).
- **Current status:** `Confirmed`

---

#### FUNC-02 — App Blocking & Daily Limits Broken Outside Active Focus Sessions; `800ms` Polling Battery Drain & Overlay Bugs
- **Finding ID:** `FUNC-02`
- **Vulnerability name:** Non-Functional Daily Limits / Schedules / Always-Block, Overlay Race & Excessive Polling (§14, §15, §28)
- **Severity:** High
- **Applicability:** Applicable
- **Affected feature:** Application Blocking, Limits, Schedules, Blocker Overlay (`:app`, `:core:domain`, `:core:data`)
- **File path:** `app/src/main/kotlin/com/focusflow/app/system/blocking/ForegroundAppDetector.kt`, `app/src/main/kotlin/com/focusflow/app/system/blocking/BlockerOverlayManager.kt`, `app/src/main/kotlin/com/focusflow/app/system/service/FocusSessionService.kt`, `core/domain/src/main/kotlin/com/focusflow/core/domain/blocking/model/BlockSchedule.kt`
- **Line number:** `ForegroundAppDetector.kt` L128-129, L206; `BlockSchedule.kt` L26-36; `BlockerOverlayManager.kt` L666
- **Evidence:**
  1. `ForegroundAppDetector.startMonitoring()` is only invoked when `FocusSession` enters `RUNNING` -> `isAlwaysBlocked`, `BlockSchedule`, and `DailyAppLimit` rules **never execute** outside an active focus timer!
  2. `ForegroundAppDetector.kt:128-129` passes `consumedDurationTodayMs = 0L, launchCountToday = 0` -> `TIME_LIMIT_EXCEEDED` and `LAUNCH_LIMIT_EXCEEDED` **never trigger** even during focus sessions!
  3. Detector wakes every `800ms`, queries `UsageEvents` (`minSdk` bug on `ACTIVITY_RESUMED` at L206), fires 7 separate Room/DataStore `.first()` calls, queries `PackageManager` & `TelecomManager` IPCs synchronously per poll!
  4. `BlockerOverlayManager` guards `showOverlay()` on a single `isShowing` boolean (switching from Blocked App A to Blocked App B still displays App A), leaks unmanaged `CoroutineScope(Dispatchers.IO)`, shows hardcoded `"18:42"` when `remainingDurationMs <= 0`, and lacks proper Back press exit to home.
  5. `BlockSchedule.isActiveAt` checks `if (!daysOfWeek.contains(dayOfWeek)) return false` before handling cross-midnight spans (`startMinuteOfDay > endMinuteOfDay`).
- **Root cause:** Detector lifecycle tied narrowly to timer service instead of continuous unlocked foreground monitoring when any blocking rule/limit/schedule/session is active, combined with unimplemented daily-usage injection and uncached 800ms polling.
- **Potential impact:** Core app-limits & schedule features fail completely for users; continuous 800ms IPC + Room polling drains battery and heats devices; stuck overlays trap/confuse users.
- **Recommended solution:** Manage foreground monitoring lifecycle cleanly across active sessions OR enabled limits/schedules/always-block rules (pausing cleanly when screen off OR device locked); cache reactive Flow snapshots in-memory via `combine` instead of 7 `.first()` queries every tick; compute real daily foreground duration & launch counts (cached + delta tracked from `UsageEvents` / `UsageStatsReader`); fix `BlockSchedule.isActiveAt` for midnight wraparound using previous-day check; update `BlockerOverlayManager` dynamically when target package changes, cancel/bind coroutine scope to overlay lifecycle, remove `"18:42"` fallback, and handle Back button gracefully (`goHome`); prefer `AccessibilityService` window events when enabled to slow/avoid polling.
- **Implemented solution:** Pending approval.
- **Regression test:** Unit tests for `BlockSchedule` midnight wraparound, daily time/launch limit enforcement (`ForegroundAppDetector` / coordinator), overlay package switching, and screen-lock pause.
- **Verification result:** Confirmed by code inspection.
- **Current status:** `Confirmed`

---

#### FUNC-03 — Ambient Audio Player Non-Functional (Missing Audio Assets, Wrong Owner, No Noisy Audio Handling)
- **Finding ID:** `FUNC-03`
- **Vulnerability name:** Broken Ambient Sound Playback & Resource Failure (§19)
- **Severity:** Medium
- **Applicability:** Applicable
- **Affected feature:** Ambient Sounds (`:app`, `:feature:timer`)
- **File path:** `app/src/main/kotlin/com/focusflow/app/system/audio/DefaultAmbientAudioPlayer.kt`, `feature/timer/src/main/kotlin/com/focusflow/feature/timer/TimerViewModel.kt`, `app/src/main/res/`
- **Line number:** `DefaultAmbientAudioPlayer.kt` L67, L132, L155 (`lint-results-debug.txt`); `app/src/main/res/` (`step 260`, `step 413`)
- **Evidence:** `app/src/main/res/raw/` contains zero sound files (`app-debug.apk` confirms only Firebase keep XMLs exist in `res/raw/`). `DefaultAmbientAudioPlayer.startPlayback()` calls `getIdentifier(resourceName, "raw", ...)` (Lint `[DiscouragedApi]`) and returns `true` even when `resId == 0`! Playback is driven from `TimerViewModel` instead of `FocusSessionService` (violating `foregroundServiceType="mediaPlayback"` background contract on Android 15+/17), and there is no `AudioManager.ACTION_AUDIO_BECOMING_NOISY` receiver for headphone disconnects.
- **Root cause:** Missing raw audio files (or programmatic Web/PCM sound synthesizer fallback), UI-coupled lifecycle, and incomplete audio focus / noisy-audio handling.
- **Potential impact:** Selecting White Noise / Rain / Forest / Stream / Coffee Shop displays `"• Playing"` silently with zero sound output and crashes/stops unexpectedly across backgrounding/headphones disconnect.
- **Recommended solution:** Either generate/bundle lightweight seamless `.ogg` loops in `app/src/main/res/raw/` mapped explicitly via `when (sound)` -> `R.raw.*` (removing `getIdentifier` reflection warning!) OR use clean synthesized PCM `AudioTrack` loop if binary assets are avoided (request owner preference in Plan!), drive playback inside `FocusSessionService` synced to session state (`RUNNING` vs `PAUSED`/idle), return `false`/surface honest error if unavailable, and register `ACTION_AUDIO_BECOMING_NOISY` while playing.
- **Implemented solution:** Pending approval.
- **Regression test:** Unit tests verifying `DefaultAmbientAudioPlayer` returns `false` on missing resources, stops cleanly on session pause/complete/noisy event, and releases resources without leaks.
- **Verification result:** Confirmed via `task-260`, `step 413` APK inspection, and `lint-results-debug.txt`.
- **Current status:** `Confirmed`

---

#### FUNC-04 — Stats & Usage Analytics Double-Counting, Aborted-Session Inflation, and Triple Scan Overload
- **Finding ID:** `FUNC-04`
- **Vulnerability name:** Inaccurate Screen Time / Focus Metrics & Performance Bottleneck (§17, §28)
- **Severity:** High
- **Applicability:** Applicable
- **Affected feature:** Statistics, Insights & Usage Tracking (`:core:data`, `:feature:stats`)
- **File path:** `core/data/src/main/kotlin/com/focusflow/core/data/usage/AndroidUsageStatsReader.kt`, `core/data/src/main/kotlin/com/focusflow/core/data/local/dao/FocusSessionDao.kt`, `feature/stats/src/main/kotlin/com/focusflow/feature/stats/StatsViewModel.kt`
- **Line number:** File-level (`AndroidUsageStatsReader.kt` L48, `StatsViewModel.kt` L589)
- **Evidence:**
  1. `AndroidUsageStatsReader` sums `UsageStatsManager.queryUsageStats(INTERVAL_DAILY, start, end)` without filtering bucket timestamps or deduplicating by package, causing multi-day bucket overlap/double-counting.
  2. `FocusSessionDao` counts `ABORTED` sessions (`completedAtEpochMs > startedAtEpochMs`) inside `observeCompletedSessionCount()` and `observeAllCompletedSessions()`, inflating completed session stats, XP estimates, and highlights.
  3. `StatsViewModel` fires `launchRefreshForRange()` inside `flatMapLatest` while also calling `refresh()` in `init` and `ON_RESUME`, triggering up to 3 parallel 31-day `UsageStatsManager` scans, and attributes orphan focus time (missing hour or midnight sessions) arbitrarily to `"12 PM"` (`index == 3`).
- **Root cause:** Unfiltered Android `UsageStats` bucket aggregation, permissive DAO SQL filter (`completedAtEpochMs > startedAtEpochMs` instead of `state = 'COMPLETED'`), and duplicate reactive refresh triggers.
- **Potential impact:** Overstated screen time & completed session metrics mislead users, and multi-thread `UsageStatsManager` scans lag the Stats screen.
- **Recommended solution:** Query/aggregate `UsageEvents` (`MOVE_TO_FOREGROUND`/`MOVE_TO_BACKGROUND` & `ACTIVITY_RESUMED`/`ACTIVITY_PAUSED` on API 29+) per calendar day in local timezone with clean interval clamping; filter `FocusSessionDao` strictly on `state = 'COMPLETED'`; deduplicate/debounce `StatsViewModel` refresh with `Mutex`/single `refreshTrigger` and remove arbitrary `"12 PM"` fallback.
- **Implemented solution:** Pending approval.
- **Regression test:** Unit tests for `AndroidUsageStatsReader` event aggregation across day boundaries, `FocusSessionDao`/`OfflineFocusSessionRepositoryTest` excluding `ABORTED` sessions, and `StatsViewModelTest` single-refresh & zero-session edge cases.
- **Verification result:** Confirmed by code inspection.
- **Current status:** `Confirmed`

---

#### FUNC-05 — Unreachable Navigation Destinations (`Onboarding`, `Rooms`), Forced Light System Bars, and Missing Database Indexes
- **Finding ID:** `FUNC-05`
- **Vulnerability name:** Dead Navigation Routes, Theme Mismatch, Unindexed DB Queries & UI Hardcoding (§24, §25, §29)
- **Severity:** Medium
- **Applicability:** Applicable
- **Affected feature:** Navigation, Theming, Rooms, Limits, Database (`:app`, `:core:data`, `:feature:*`)
- **File path:** `app/src/main/kotlin/com/focusflow/app/navigation/AppNavHost.kt`, `app/src/main/kotlin/com/focusflow/app/MainActivity.kt`, `core/data/src/main/kotlin/com/focusflow/core/data/local/entity/*`, `feature/limits/*`, `feature/rooms/*`, `feature/stats/components/*`
- **Line number:** `MainActivity.kt` L49; `StatsHeader.kt` L81-95 (`42.dp` touch target); `FocusSessionEntity`/`TaskEntity`/`AppUsageEntity` (entities lack indexes)
- **Evidence:**
  1. `ROUTE_ONBOARDING` and `ROUTE_ROOMS` exist in `AppNavHost.kt` without any navigation entry point (Rooms social tab is unreachable; first-run Onboarding is skipped straight to Home).
  2. `MainActivity` hardcodes `Color.White` surface & `SystemBarStyle.light`, ignoring `UserPreferencesRepository.getAppearanceTheme()`.
  3. Zero `strings.xml` files exist in `:feature:limits` and `:feature:rooms`, and `ScreenTimeSummaryCard`/`TimeRangeSelector` hardcode English strings directly (`AGENTS.md`: "Strings go in resources"). `StatsHeader` buttons use `42.dp` (< `48.dp` min touch target).
  4. `AppUsageEntity`, `FocusSessionEntity`, `TaskEntity`, `LeaderboardEntryEntity` lack Room `@Index` annotations on frequently filtered columns (`epochDay`, `startedAtEpochMs`, `state`, `scope`, `isCurrentFocus`).
  5. 552 Detekt violations, 99 Lint warnings (deprecated `hiltViewModel`, `LocalClipboardManager`, `Icons.Filled.ExitToApp`, `unsafeCheckOpNoThrow`, `recycle()`, `UnusedResources`, unused parameters).
- **Root cause:** Iterative vibe-coding left navigation routes disconnected, preferences unwired to activity chrome, hardcoded UI prototypes, and unindexed SQLite schemas.
- **Potential impact:** Entire Focus Rooms feature invisible to users; Accessibility TalkBack/touch target & i18n violations; full-table SQLite scans as history grows; failing CI checks (`detekt`, `lintDebug`).
- **Recommended solution:** Wire `ROUTE_ONBOARDING` cleanly on first launch (`hasCompletedOnboarding == false`) and add Focus Rooms entry point (keeping existing 4-5 bottom bar or Profile/Home entry — confirm UX preference in Plan); wire dark/light/system theme preference to `MainActivity`/`FocusFlowTheme`; move all UI strings to `strings.xml`; add Room `@Index`es via tested v6->v7 migration; fix 48dp touch targets; resolve deprecated APIs, unused code, and Detekt/Lint failures.
- **Implemented solution:** Pending approval.
- **Regression test:** Compose UI navigation tests (Onboarding -> Login/Home -> Timer/Rooms), Theme switch test, Room migration & DAO index `EXPLAIN QUERY PLAN` check, zero-error Lint & Detekt passes.
- **Verification result:** Confirmed by code inspection, Detekt output (`task-56.log`), and Lint report (`lint-results-debug.txt`).
- **Current status:** `Confirmed`
