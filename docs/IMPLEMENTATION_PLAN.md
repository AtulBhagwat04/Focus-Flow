# FocusFlow – Prioritized Remediation & Implementation Plan

**Stage:** Stage B (Implementation Plan awaiting explicit owner approval prior to modifying application source code).
**Strict Constraints Preserved:**
- Preserve `applicationId` (`com.focusflow.app`), package namespace (`com.focusflow.*`), signing identity, UI/UX visual design/colors/typography/animations/navigation (fixing only confirmed defects/unreachable routes with approval), and existing working features.
- No destructive Room migrations (preserve all existing user data via versioned schema exports + `Migration(6, 7)`).
- No mock data fallbacks, hardcoded credentials, or suppressed compiler/lint/detekt errors.
- Work in small, independently testable vertical batches, verifying build + unit tests + lint/detekt at each step.

---

## Approvals & Owner Decisions Needed Before Coding

1. **Backend / Firebase Scope (`SEC-01`, `SEC-02`, `SEC-05`, `SEC-10`):**
   - Approve tightening `firestore.rules` (denying client writes to `/leaderboards`, restricting `/rooms/{roomId}` updates, protecting `/users/{uid}` gamification/XP/streak aggregates, hiding private `accessCode` inside private subdoc/server check) AND creating version-controlled `database.rules.json` for Firebase RTDB.
   - Note: No Cloud Functions source directory exists in this workspace. Should I lock client writes in rules now and document the companion Cloud Functions contract (marking remote deployment `Unverified` until you deploy Functions + download updated `google-services.json` with SHA-1/Web Client ID in `.env`), or keep `firestore.rules` changes staged only?
2. **Missing Ambient Audio Assets (`FUNC-03`):**
   - `app/src/main/res/raw/` currently contains **zero** sound files (`.mp3`/`.ogg`/`.wav`). Do you want me to implement a clean, zero-binary-bloat **procedural PCM audio synthesizer** (`AudioTrack` for White Noise / Rain / Forest / Stream / Coffee Shop with smooth envelope) OR wire explicit `R.raw.*` lookup expecting your licensed `.ogg` assets? (Synthesized PCM works 100% offline immediately with zero 3rd-party audio bloat; we can support optional `res/raw` override if present!)
3. **Unreachable `ROUTE_ONBOARDING` & `ROUTE_ROOMS` + `ROUTE_SETTINGS` (`FUNC-05`):**
   - Confirm wiring:
     - Route first-time launch (`hasCompletedOnboarding == false`) to `OnboardingScreen` once before Login/Home.
     - Surface `ROUTE_ROOMS` (Focus Rooms / Leaderboard / Buddies) via an explicit entry card on `HomeScreen` / `ProfileScreen` (or 5th/updated navigation slot — preserving existing 4-item bottom nav + clean Home/Profile entry card avoids breaking existing UI chrome).
     - Replace overloaded `Settings -> PermissionHealth` shortcut or add Settings/Preferences controls cleanly inside Profile/Settings sheet.
4. **Play Policy Permissions (`SEC-06`, `SEC-13`, `SEC-18`):**
   - Confirm replacing `QUERY_ALL_PACKAGES` with explicit `<queries>` launcher/dialer/settings/browser intents (`fixes :app:lintDebug error`).
   - Confirm replacing `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` with `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` (`fixes [BatteryLife] Play Policy warning`) and stripping unused `androidx.biometric` + `AD_ID` / `ACCESS_ADSERVICES_*` permissions if FocusFlow runs zero ads.

---

## Batch 1 – Critical Security Rules, Secret Hygiene & Backend Isolation (`SEC-01`, `SEC-02`, `SEC-05`, `SEC-09`, `SEC-10`, `SEC-16`)

| Attribute | Details |
| :--- | :--- |
| **Problems Addressed** | Unrestricted `/rooms` updates & plaintext private `accessCode`; client-writable `/leaderboards` & `/users` gamification fields; missing RTDB rules; JSON injection in export; empty `FIREBASE_WEB_CLIENT_ID` crash handling; mock leaderboard/friend seeding |
| **Root Causes** | Permissive prototype `firestore.rules`; missing `database.rules.json`; raw JSON string interpolation; prototype mock fallbacks; missing guard on empty Web Client ID |
| **Affected Files** | `firestore.rules`, `database.rules.json` (new), `core/data/.../sync/FirestoreSyncRepository.kt`, `core/data/.../social/FirestoreLeaderboardRepository.kt`, `core/data/.../social/FirestoreFriendsRepository.kt`, `core/data/.../social/FirestoreFocusRoomRepository.kt`, `core/data/.../social/FirebasePresenceRepository.kt`, `feature/home/.../login/GoogleAuthHelper.kt` |
| **Proposed Changes** | 1. Harden `firestore.rules`: deny `/leaderboards/**` client writes (`allow write: if false;`); guard `/users/{uid}` update so client cannot alter `xp`, `level`, `coins`, `currentStreakDays`, `longestStreakDays`, `totalFocusMinutes`; enforce `hostUserId` & allowed fields on `/rooms/{roomId}` and restrict `participants/{uid}` writes to `request.auth.uid == uid`; move private room `accessCode` check out of public read (`secrets/accessCode` doc unreadable by non-host).<br>2. Add `database.rules.json` for RTDB `presence` & `room_presence` (`auth != null && auth.uid == $uid` + field validation).<br>3. Rewrite `exportUserDataJson()` using `@Serializable` DTOs + `kotlinx.serialization.json.Json`.<br>4. Remove `seedDefaultLeaderboard()` and fake `user_$normalizedCode` friend creation; emit clean typed errors/empty states; require `RoomEntity`/`FocusRoom` private code hashing or host-only visibility.<br>5. Add explicit `WEB_CLIENT_ID.isBlank()` configuration guard in `GoogleAuthHelper`. |
| **Dependencies** | None (First batch). Full production enforcement requires deploying updated `firestore.rules` / `database.rules.json` & companion Cloud Functions. |
| **Regression Risks** | Client leaderboard/sync will no longer optimistically write global leaderboard docs directly to Firestore (expected per security architecture; UI continues reading local + server leaderboard). |
| **Testing Strategy** | Add unit tests for JSON escaping (`"`, `\`, `\n`), empty leaderboard & friend-not-found states, blank Web Client ID handling, and sync payload field allowlist. (Remote Firebase Emulator execution `Unverified` unless Firebase CLI emulator installed.) |

---

## Batch 2 – Authentication Session Lifecycle & Cross-Account Isolation (`SEC-03`, `SEC-04`, `SEC-16`)

| Attribute | Details |
| :--- | :--- |
| **Problems Addressed** | Forced anonymous re-login blocks logout & account switch; Room DB & DataStore retain prior account data; `OfflineTaskRepository` uploads prior user's tasks to new UID & keeps permanent singleton listener; incomplete `deleteAccount()`; hardcoded `"Atul Bhagwat"` & non-persisted `onUpdateDisplayName` |
| **Root Causes** | `ProfileViewModel` calls `signInAnonymously()` in `init`/`signOut`/`deleteAccount`; `@Singleton` auth listener blindly syncs local Room to new UID; missing multi-account cache clearing; missing `FirebaseAuthRecentLoginRequiredException` handling |
| **Affected Files** | `feature/profile/.../ProfileViewModel.kt`, `feature/profile/.../ProfileScreen.kt`, `core/data/.../auth/FirebaseAuthRepository.kt`, `core/data/.../repository/OfflineTaskRepository.kt`, `core/data/.../local/FocusFlowDatabase.kt`, `core/data/.../sync/SyncWorker.kt`, `app/.../navigation/AppNavHost.kt` |
| **Proposed Changes** | 1. Remove `signInAnonymously()` from `ProfileViewModel.init`, `onSignOutClicked()`, and `onDeleteAccountClicked()` (guest mode starts explicitly from Login or explicit onboarding choice, never overriding Google logout).<br>2. On `signOut()` and `deleteAccount()`: stop foreground session/blocking if needed, cancel WorkManager sync work, clear RTDB presence, clear user-owned Room tables inside `withTransaction` (`clearAllUserTables`), clear account-tied DataStore keys (`uid`/sync anchors).<br>3. Remove permanent `@Singleton` Firestore `addSnapshotListener` & cross-UID batch push from `OfflineTaskRepository`; bind task/profile sync to explicit lifecycle-scoped observation / `WorkManager` keyed by `uid`.<br>4. Surface `FirebaseAuthRecentLoginRequiredException` on `deleteAccount()` cleanly; clear `/users/{uid}/sessions`, `/users/{uid}/tasks`, `/users/{uid}/settings`, `/users/{uid}/friends`, hosted rooms, and RTDB presence before `user.delete()`.<br>5. Replace hardcoded `"Atul Bhagwat"` fallback with string resource and persist `onUpdateDisplayName` to Firebase Auth + `/users/{uid}`. |
| **Dependencies** | Depends on Batch 1 (`firestore.rules` & sync repository). |
| **Regression Risks** | Signing out cleanly clears local cached stats/tasks for that account; ensure upgrading guest -> Google account via `linkGoogleAccount()` preserves the SAME UID so local data stays intact! |
| **Testing Strategy** | Unit tests covering User A -> logout -> User B transition verifying zero Room/Firestore leakage, guest -> Google `linkWithCredential` preserving data, and `FirebaseAuthRecentLoginRequiredException` error state. |

---

## Batch 3 – Android Manifest, Component Security, Permissions, Accessibility Compliance & Logging (`SEC-06`, `SEC-07`, `SEC-08`, `SEC-12`, `SEC-13`, `SEC-15`, `SEC-18`)

| Attribute | Details |
| :--- | :--- |
| **Problems Addressed** | `QUERY_ALL_PACKAGES` lint error; `USE_BIOMETRIC`/`USE_FINGERPRINT`/`AD_ID` merged unnecessarily; `SafeListPolicy` `startsWith("com.focusflow")` bypass; `LimitsViewModel.isAccessibilityEnabled = true` skips Play disclosure; malformed Accessibility component intent; `ScreenStateReceiver` missing `RECEIVER_NOT_EXPORTED` & wakes behind lock screen; `Log.d` logs package names; `backup_rules.xml` / `data_extraction_rules.xml` incomplete |
| **Root Causes** | Overbroad manifest permissions; transitive library pulls; naive prefix match; hardcoded UI permission flag; pre-API-33 receiver registration; unguarded `Log.d` |
| **Affected Files** | `app/src/main/AndroidManifest.xml`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `app/proguard-rules.pro`, `app/src/main/res/xml/{backup_rules,data_extraction_rules}.xml`, `core/domain/.../safelist/SafeListPolicy.kt`, `app/.../system/accessibility/FocusAccessibilityService.kt`, `app/.../system/blocking/ScreenStateReceiver.kt`, `app/.../system/blocking/ForegroundAppDetector.kt`, `app/.../system/permission/AndroidPermissionChecker.kt`, `feature/limits/.../LimitsViewModel.kt`, `core/data/.../repository/OfflineAdvancedBlockingRepository.kt` |
| **Proposed Changes** | 1. Replace `QUERY_ALL_PACKAGES` with `<queries>` launcher + dialer/settings/SMS intents.<br>2. Upgrade `credentials` `1.5.0-rc01` -> stable (`1.6.0` or verified compatible version), trace & remove unused `androidx.biometric` / biometric permissions, disable `AD_ID` (`google_analytics_adid_collection_enabled=false` + `tools:node="remove"` if no ads).<br>3. Tighten `backup_rules.xml` & `data_extraction_rules.xml` to exclude sensitive prefs/usage databases.<br>4. Fix `SafeListPolicy` to exact own package ID matching (`"com.focusflow.app"`, `"com.focusflow.app.debug"` or injected runtime `ownPackageName`), never prefix wildcard.<br>5. Fix `LimitsViewModel` to collect live `PermissionHealthRepository` for `isAccessibilityEnabled`, persist explicit prominent-disclosure acceptance in DataStore before launching Accessibility Settings, fix `ComponentName(context, FocusAccessibilityService::class.java)`, handle deprecated `AccessibilityNodeInfo.recycle()` / `unsafeCheckOpNoThrow`, wire `FirebaseRemoteConfig` kill switch & selectors into `OfflineAdvancedBlockingRepository`, pass complete `BlockingSignals` & fix `onEmergencyPass` + single collector lifecycle in `FocusAccessibilityService`.<br>6. Register `ScreenStateReceiver` with `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)` + check `KeyguardManager.isKeyguardLocked` + `ACTION_USER_PRESENT`.<br>7. Remove package/rule `Log.d` in `ForegroundAppDetector` + add ProGuard `-assumenosideeffects` Log stripping for release.<br>8. Replace `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` with `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` (`[BatteryLife]` lint fix) and guard API 29 `ACTIVITY_RESUMED` (`[InlinedApi]` fix). |
| **Dependencies** | None with Batches 1–2 (independent Android system hardening). |
| **Regression Risks** | Removing `QUERY_ALL_PACKAGES` must still allow `AndroidAppListRepository` to list all user-installed launcher apps (WhatsApp, YouTube, Instagram, browsers, games). Test launcher query thoroughly. |
| **Testing Strategy** | `SafeListPolicy` priority matrix tests (`com.focusflow.evil` blocked, exact self/dialer/settings/launcher/user-essential never blocked); `LimitsViewModel` disclosure-gate tests; `ScreenStateReceiver` lockscreen tests; `:app:lintDebug` passes with 0 errors. |

---

## Batch 4 – Authoritative Focus Timer State Machine, Monotonic Clock, Reboot Recovery & Ambient Audio (`FUNC-01`, `FUNC-03`)

| Attribute | Details |
| :--- | :--- |
| **Problems Addressed** | Wall-clock time manipulation & drift; 3 competing completion callers; non-idempotent completion & early `ACTION_STOP` completion; 1Hz DB/WorkManager writes for task progress; missing `BOOT_COMPLETED`/`TIME_CHANGED` recovery; uncancelled child coroutine in `FocusSessionService`; **`HomeViewModelTest` infinite hang**; silent/broken `DefaultAmbientAudioPlayer` & missing `res/raw` assets + noisy audio disconnect |
| **Root Causes** | Wall-clock intervals without `elapsedRealtime()`; UI-side completion logic & eager `viewModelScope` infinite loops; non-transactional repository; UI-driven audio playback with missing raw assets |
| **Affected Files** | `core/common/.../time/Clock.kt`, `core/domain/.../model/FocusSession.kt`, `core/data/.../local/entity/FocusSessionEntity.kt`, `core/data/.../local/dao/FocusSessionDao.kt`, `core/data/.../repository/OfflineFocusSessionRepository.kt`, `app/.../system/service/FocusSessionService.kt`, `app/.../system/audio/DefaultAmbientAudioPlayer.kt`, `app/src/main/AndroidManifest.xml`, new `BootCompletedReceiver.kt`, `feature/timer/.../TimerViewModel.kt`, `feature/home/.../HomeViewModel.kt` |
| **Proposed Changes** | 1. Extend `Clock` with `elapsedRealtime(): Long` and inject `Clock` everywhere (eliminate all 15+ raw `System.currentTimeMillis()` calls in `app`, `core`, `feature`).<br>2. Persist `startElapsedMs`, `pausedAccumulatedMs`, `startedAtEpochMs`, `targetDurationMs` on `FocusSessionEntity`; reconcile smoothly across clock changes (`elapsedRealtime`) AND device reboots (wall-clock fallback anchored on boot via new exported `BOOT_COMPLETED` receiver + `TIME_CHANGED` handling).<br>3. Consolidate active-session exclusivity & idempotent transitions (`startSession`, `pauseSession`, `resumeSession`, `completeSession`, `abortSession`) inside `OfflineFocusSessionRepository` guarded by `Mutex` + Room `@Transaction`. Ensure `FocusSessionDao` counts ONLY `state = 'COMPLETED'`.<br>4. Drive session completion exclusively from `FocusSessionService` (fix uncancelled child job inside `collectLatest`, fix `ACTION_STOP` to call `abortSession` when early vs `completeSession` only when target reached). Make `HomeViewModel` / `TimerViewModel` pure reactive observers + display tickers using `SharingStarted.WhileSubscribed` / bounded display ticks (fixing the `HomeViewModelTest` infinite `advanceUntilIdle()` hang!).<br>5. Throttle task focus progress updates (on pause, abort, complete, or 60s checkpoint — not every 1s).<br>6. Move ambient sound lifecycle control into `FocusSessionService`, implement seamless fallback/AudioTrack synthesis (or `R.raw.*` per approval) returning `false` cleanly on missing audio, and register `ACTION_AUDIO_BECOMING_NOISY` while playing. |
| **Dependencies** | Room schema change requires Batch 6's `Migration(6, 7)` BEFORE runtime execution on upgrades (keep Room schema + migration bundled or ordered before app tests). |
| **Regression Risks** | Timer ticks UI must still update smoothly every second while open without blocking `TestCoroutineScheduler.advanceUntilIdle()`; audio focus must yield/duck gracefully on phone calls. |
| **Testing Strategy** | Monotonic countdown, clock-tamper immunity, single-completion race, early stop -> `ABORTED`, reboot reconciliation, fixed `HomeViewModelTest`, `TimerViewModelTest`, `DefaultAmbientAudioPlayer` tests. |

---

## Batch 5 – Unified App Blocking Pipeline, Real Daily Limits, Schedule Wrap Fix & Overlay Hardening (`FUNC-02`, `SEC-11`)

| Attribute | Details |
| :--- | :--- |
| **Problems Addressed** | Limits, schedules & `isAlwaysBlocked` dead outside focus sessions; `consumedDurationTodayMs=0` & `launchCountToday=0` hardcoded; `800ms` 7-DB-query + 2-IPC polling drain; `BlockSchedule.isActiveAt` broken across midnight; overlay doesn't update package when switching blocked apps, leaks coroutine scope, shows `"18:42"` placeholder |
| **Root Causes** | `ForegroundAppDetector` only started inside `RUNNING` session; daily usage not fed to `BlockingSignals`; uncached DB reads on 800ms loop; naive weekday check before midnight split; boolean `isShowing` overlay lock |
| **Affected Files** | `app/.../system/blocking/ForegroundAppDetector.kt`, `app/.../system/blocking/BlockerOverlayManager.kt`, `app/.../system/service/FocusSessionService.kt`, `app/.../system/accessibility/FocusAccessibilityService.kt`, `core/domain/.../blocking/model/BlockSchedule.kt`, `core/domain/.../blocking/model/DailyAppLimit.kt`, `core/data/.../repository/OfflineBlockRuleRepository.kt` |
| **Proposed Changes** | 1. Introduce reactive in-memory state cache (`combine` over active session, rules, limits, schedules, user essentials, emergency pass, strict mode, safe-list role cache) so monitoring consumes **zero** repeated `.first()` DB reads per tick.<br>2. Start lightweight monitoring service whenever **any** active focus session, `isAlwaysBlocked`, enabled `BlockSchedule`, or active `DailyAppLimit` exists — pause completely when screen is off OR keyguard locked; adapt polling interval cleanly (`1500ms` normal / slower when Accessibility window-change events handle primary transitions).<br>3. Supply real per-app today duration & launch count to `BlockingSignals` via cached daily summary + incremental session delta.<br>4. Fix `BlockSchedule.isActiveAt` cross-midnight day calculation (`previousDayOfWeek` when `minuteOfDay < endMinuteOfDay` and `startMinuteOfDay > endMinuteOfDay`) and enforce valid `0..1439` / positive duration bounds in domain models.<br>5. Fix `BlockerOverlayManager` to update displayed app/reason cleanly when blocked package changes, bind overlay scope cleanly to window attach/detach (cancelling jobs on hide), remove `"18:42"` placeholder, and handle Back button reliably. |
| **Dependencies** | Depends on Batch 3 (`SafeListPolicy`, `ScreenStateReceiver`) & Batch 4 (`FocusSessionService`). |
| **Regression Risks** | Always-on monitoring when limits exist must show explicit persistent notification if foreground service is active and obey Android 14+ foreground service restrictions without crashing if notification permission denied. |
| **Testing Strategy** | Tests for `BlockSchedule` midnight wraparound, limits/schedules active when session is `IDLE`, daily time & launch limit blocking, overlay swap from blocked App A -> B, screen-locked pause. |

---

## Batch 6 – Database Integrity (Non-Destructive Migration v6 -> v7 + Indexes) & Usage/Stats Accuracy (`SEC-14`, `FUNC-04`)

| Attribute | Details |
| :--- | :--- |
| **Problems Addressed** | `.fallbackToDestructiveMigration()` + `exportSchema = false`; missing Room indexes; `AndroidUsageStatsReader` `INTERVAL_DAILY` double-counting; `FocusSessionDao` counting `ABORTED` sessions; `StatsViewModel` triple concurrent scans & `"12 PM"` fallback; `DailyUsageEntity` / `FocusSession` validation |
| **Root Causes** | Prototype Room builder; unfiltered `queryUsageStats`; loose `completedAtEpochMs > startedAtEpochMs` SQL filter; `flatMapLatest` + `init` + `ON_RESUME` refresh overlap |
| **Affected Files** | `core/data/build.gradle.kts`, `core/data/.../di/DataModule.kt`, `core/data/.../local/FocusFlowDatabase.kt`, `core/data/.../local/entity/*`, `core/data/.../local/dao/FocusSessionDao.kt`, `core/data/.../usage/AndroidUsageStatsReader.kt`, `core/data/.../repository/OfflineUsageStatsRepository.kt`, `feature/stats/.../StatsViewModel.kt` |
| **Proposed Changes** | 1. Configure KSP `room.schemaLocation` + `exportSchema = true`, reconstruct/snapshot exact v6 schema JSON, create `Migration(6, 7)` adding new timer columns (`startElapsedMs`, `pausedAccumulatedMs`) and SQLite indexes (`focus_sessions(state, startedAtEpochMs)`, `app_usage(epochDay, packageName)`, `tasks(isCurrentFocus, isCompleted)`, `leaderboard_entries(scope, rank)`), and replace `.fallbackToDestructiveMigration()` with `.addMigrations(MIGRATION_6_7)`.<br>2. Rewrite `AndroidUsageStatsReader` day aggregation to inspect `UsageEvents` within `[dayStartMs, dayEndMs]` accurately (supporting `ACTIVITY_RESUMED`/`ACTIVITY_PAUSED` on API 29+ and `MOVE_TO_FOREGROUND`/`MOVE_TO_BACKGROUND` on API 26–28, deduplicating/clamping open intervals cleanly at midnight boundaries).<br>3. Fix `FocusSessionDao` queries so completed counts/summaries filter strictly on `state = 'COMPLETED'`.<br>4. Consolidate `StatsViewModel` refresh through a debounced/mutex-protected single channel, removing overlapping scans and arbitrary `"12 PM"` fallback (`index == 3`). |
| **Dependencies** | Pairs directly with Batch 4 (`FocusSessionEntity` columns). |
| **Regression Risks** | Schema hash mismatch on existing v6 installs crashes if v6->v7 DDL doesn't match prior v6 schema verbatim! Must verify existing v6 `FocusFlowDatabase_Impl` generated SQL before finalizing v6 JSON & `MIGRATION_6_7`. |
| **Testing Strategy** | `MigrationTestHelper` (Robolectric/AndroidX) verifying existing v6 rows (sessions, tasks, rules, schedules, limits, essentials, channels, tags) survive upgrade to v7 intact; `AndroidUsageStatsReader` interval unit tests; `StatsViewModelTest` single-refresh & zero-empty-state tests. |

---

## Batch 7 – Architecture, Compose UI Polish, Navigation Wiring, Dark Theme & Static Analysis (`FUNC-05`, `SEC-18`)

| Attribute | Details |
| :--- | :--- |
| **Problems Addressed** | Unreachable `ROUTE_ONBOARDING` & `ROUTE_ROOMS`; forced light system bars ignoring dark theme preference; `TimerScreen` directly checking `AppOpsManager`; hardcoded UI strings in `:feature:limits`, `:feature:rooms`, `:feature:stats`; `42.dp` touch targets (`StatsHeader`); duplicate/unused PNGs & strings; deprecated API warnings; 552 Detekt violations |
| **Root Causes** | Rapid UI iteration without central string resources, theme wiring, or Detekt/Lint cleanup |
| **Affected Files** | `app/.../MainActivity.kt`, `app/.../navigation/AppNavHost.kt`, `feature/timer/.../TimerScreen.kt`, `feature/limits/src/main/res/values/strings.xml` (new), `feature/rooms/src/main/res/values/strings.xml` (new), `feature/stats/...`, `feature/profile/...`, `feature/home/...`, `app/src/main/res/*`, `detekt.yml` (check only, fix code first) |
| **Proposed Changes** | 1. Wire `OnboardingScreen` on first run and expose `ROUTE_ROOMS` cleanly in `AppNavHost` (and clean Settings controls without replacing existing visual language).<br>2. Collect theme preference (`Light`/`Dark`/`System`) cleanly in `MainActivity` (`isSystemInDarkTheme()` / `enableEdgeToEdge`) and ensure dark theme surface tokens work consistently without altering default light aesthetics.<br>3. Move `AppOpsManager` check out of `TimerScreen` into `TimerViewModel`/`PermissionHealthRepository`; migrate all hardcoded strings in `:feature:limits`, `:feature:rooms`, and `:feature:stats` into `strings.xml`; raise `StatsHeader` buttons to `48.dp`; migrate deprecated `hiltViewModel`, `LocalClipboard`, `Icons.AutoMirrored.Filled.ExitToApp`, `isStatusBarContrastEnforced`.<br>4. Clean unused `res/drawable/images/*`, duplicate bitmaps/unused strings, and remediate Detekt findings (`MagicNumber` constants, decompose `LongMethod`, `CyclomaticComplexMethod`, remove dead params/functions) so `.\gradlew.bat detekt` & `:app:lintDebug` pass cleanly. |
| **Dependencies** | Runs after functional/data batches 1–6 stabilize. |
| **Regression Risks** | Refactoring large composables (`HomeScreen`, `TasksScreen`, `OnboardingScreen`, `TimerScreen`, `ProfileScreen`, `LimitsScreen`) requires careful visual & behavior regression testing. |
| **Testing Strategy** | Snapshot/semantic Compose UI tests (Robolectric / `compose-ui-test-junit4` in `testDebugUnitTest` or `androidTest`), full `detekt`, `:app:lintDebug`, `assembleDebug`, and `assembleRelease`. |

---

## Batch 8 – Automated Testing Expansion & Release Verification (Phase 7 & Stage D)

| Attribute | Details |
| :--- | :--- |
| **Problems Addressed** | Zero tests in `:feature:rooms` and `:app`; zero Room migration tests; zero Compose UI tests; zero security regression tests (cross-account isolation, deep-link/component abuse, negative inputs, JSON injection, duplicate rewards) |
| **Proposed Changes** | 1. Add unit & Robolectric tests across `:app`, `:core:domain`, `:core:data`, and `:feature:*` covering timer elapsed-time/reboot/race recovery, blocking engine every priority combination, `BlockSchedule` midnight wrap, `AndroidUsageStatsReader` day boundaries, Room `Migration(6, 7)`, JSON escaping, cross-account purge, `RoomsViewModel`, and `MainActivity`/service managers.<br>2. Add Compose UI / security regression tests covering onboarding/auth navigation guards, focus start/pause/complete flows, permission-denied/revoked fallbacks, accessibility disclosure acceptance gate, negative input rejection, and settings.<br>3. Re-audit all diffs, run full `detekt`, `:app:lintDebug`, `testDebugUnitTest`, `assembleDebug`, `assembleRelease` (signing verified only if owner configures keystore), `llvm-readelf` 16KB alignment re-check, and check connected device/emulator availability.<br>4. Write `docs/FIX_REPORT.md`, `docs/TEST_REPORT.md`, and `docs/RELEASE_CHECKLIST.md`. |
| **Verification Scope** | Honest separation of passed unit/Robolectric/build/static checks vs `Unverified` backend deployment / Cloud Functions / unavailable physical OEM hardware scenarios. |
