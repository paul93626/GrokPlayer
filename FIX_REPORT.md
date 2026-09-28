# GrokPlayer 수정 보고서 (2026-09-26)

코드 리뷰(재생 엔진·GPU 보간·UI/UX)에서 나온 우선순위 항목을 반영했습니다.

## 검증 결과

| 항목 | 수정 전 | 수정 후 |
|---|---|---|
| `assembleDebug` | 성공 | 성공 |
| 유닛 테스트 | 17/17 통과 | **23/23 통과** (6개 추가) |
| `lintDebug` | **실패 — 오류 70, 경고 33** | **통과 — 오류 0, 경고 32** |

`./gradlew assembleDebug testDebugUnitTest lintDebug --rerun-tasks` 기준(JDK: Android Studio JBR)입니다.
기기나 에뮬레이터에서는 실행하지 않았습니다. 아래 "실기기 확인 필요"를 참고하세요.

- 백업: `backup/before-fixes-20260926.zip` (수정 전 `app/src`, Gradle 설정)
- 전체 diff: `backup/changes-20260926.patch`

## 1. MediaSession + MediaStyle 알림 (HIGH)

**문제:** `MediaSession`이 없어서 블루투스/헤드셋 버튼, 잠금화면, 빠른 설정 미디어 카드, Wear, Android Auto에서 조작이 안 됐습니다. 알림도 일반 `NotificationCompat`이었습니다.

**수정**
- `PlayerEngine.kt`: media3 `MediaSession`을 엔진이 소유합니다. 세션 액티비티는 `MainActivity`로 연결했습니다.
  - `rebuildPlayer()`(디코더 전환)에서 `mediaSession.player = created`로 새 플레이어에 세션을 다시 연결합니다.
  - `release()`에서 플레이어보다 먼저 세션을 해제합니다.
  - 세션 ID는 엔진마다 고유하게 만들었습니다. 플레이어 화면이 잠깐 겹쳐도 ID 충돌로 크래시가 나지 않습니다.
- `ActivePlayback.kt`: 서비스가 세션을 참조할 수 있도록 `session` 필드를 추가했습니다.
- `PlaybackService.kt`: 알림에 `MediaStyleNotificationHelper.MediaStyle(session)`을 적용했습니다. 축소 보기에는 이전/재생·일시정지/다음이 보입니다.
  - 기존 알림 액션과 브로드캐스트 리시버는 그대로 유지했습니다(API 32 이하 호환).

## 2. 오디오 포커스 (리뷰 정정 + 개선)

리뷰에서는 "오디오 포커스 처리 없음"으로 보고했지만, 실제로는 이미 `setAudioAttributes(AudioAttributes.DEFAULT, true)`로 처리되고 있었습니다. 리뷰어가 grep으로 놓친 오탐입니다.

그래서 속성만 `USAGE_MEDIA` + `AUDIO_CONTENT_TYPE_MOVIE`로 명시했습니다(`MovieAudioAttributes`). 시스템이 영상 콘텐츠에 맞게 덕킹/일시정지를 판단합니다.

## 3. 포그라운드 서비스 시작 경합 / 권한 (HIGH + MED)

**문제**
- 백그라운드로 나갈 때(ON_STOP) 알림 권한 대화상자를 띄우면서 서비스도 시작했습니다. 권한을 허용하면 서비스가 한 번 더 시작됐습니다.
- ON_START에서 `stopService`를 무조건 호출했습니다. 앱을 빠르게 나갔다 돌아오면 `startForeground()` 호출 전에 서비스가 중지될 수 있었고, 이 경우 `ForegroundServiceDidNotStartInTimeException`으로 크래시가 납니다.
- API 31 이상의 백그라운드 시작 거부(`ForegroundServiceStartNotAllowedException`)를 처리하지 않았습니다.

**수정**
- `PlayerScreen.kt`
  - 알림 권한은 백그라운드 재생 설정이 켜져 있고 재생이 시작될 때 **포그라운드에서 한 번만** 요청합니다. 권한이 없어도 FGS는 동작하고, 알림만 숨겨집니다.
  - ON_STOP: `ActivePlayback.backgroundWanted = true` 후 서비스를 시작합니다. 시스템이 시작을 거부하면 재생을 일시정지합니다.
  - ON_START: `backgroundWanted = false`로 바꾸고, **실행 중인 서비스만** 중지합니다.
  - `startPlaybackService()`는 이제 `Boolean`을 반환하고 `IllegalStateException`/`SecurityException`을 잡습니다.
- `PlaybackService.kt`: 요청마다 먼저 `startForeground()`를 호출하고, 그 뒤 `backgroundWanted`가 false면 `stopSelf()`합니다. 시작 도중 사용자가 돌아와도 크래시 없이 정리됩니다.
- `PlayerActionReceiver.kt`: 알림의 정지 버튼을 누르면 `backgroundWanted`를 해제합니다.

## 4. GPU 보간

### 4-1. 지오메트리 원자화 (HIGH)

**문제:** `texW/texH/bufferW/bufferH/rotation`이 각각 `@Volatile` 필드라서 메인/재생 스레드가 차례로 썼습니다. 회전이 바뀌는 순간 GL 스레드가 일부만 바뀐 값을 읽어, 한 프레임이 틀어진 방향이나 크기로 그려질 수 있었습니다.

**수정**
- `InterpSession.kt`: 불변 `FrameGeometry` 스냅샷 하나(`@Volatile var geometry`)로 바꿨습니다. `FrameGeometry.of()`가 회전 시 가로·세로를 교환합니다.
- `DefaultInterpolationHost.kt`: `applyGeometry`와 `setVideoSize`가 스냅샷을 한 번에 게시합니다.
- `GlInterpEngine.kt`: `latchOne()`에서 프레임당 **한 번만** 읽고, 같은 값을 `copyExternal()`과 `blitOes()`에 전달합니다.

### 4-2. 발열 대응 (HIGH)

**문제:** 발열·배터리 상태와 관계없이 매 프레임 모션 추정과 워프를 수행했습니다.

**수정**
- `InterpMath.kt`: `thermalCapFor(status)`를 추가했습니다. MODERATE이면 MOTION→BLEND, SEVERE 이상이면 OFF로 내립니다.
  - `resolveEffectiveMode()`와 `resolveFallbackReason()`에 `thermalCap` 인자를 추가했습니다. 기본값이 MOTION이라 기존 호출과 동작은 그대로입니다.
  - 상한에 걸리면 HUD의 대체 사유에 `thermal`이 표시됩니다.
- `DefaultInterpolationHost.kt`: API 29 이상에서 `PowerManager.addThermalStatusListener`를 등록하고, `release()`에서 해제합니다.
- `GlInterpEngine.kt`: 그리기 경로에 상한을 적용했습니다. 또 프레임 드레인 시 **실제로 MOTION으로 렌더링할 때만** 모션 추정을 돌립니다. 이전에는 BLEND 모드에서도 compute를 수행했습니다.

### 4-3. 배속과 보간 위상 (MED)

**문제:** `blendProgress()`가 벽시계 시간을 미디어 PTS 간격과 직접 비교했습니다. 그래서 0.9~1.1배속에서 보간 위상이 최대 10% 어긋났습니다.

**수정:** `blendProgress(elapsed, gap, speed)`로 바꿔 경과 시간에 배속을 곱합니다. 잘못된 배속 값(0, NaN)이 들어오면 1배속으로 처리합니다.

### 4-4. 리뷰 정정: `pending.set(0)` 경합 (수정 안 함)

프레임 도착 리스너와 `drainFrames()`는 같은 GL 핸들러 스레드에서 실행됩니다. 그래서 리뷰가 지적한 경합은 발생하지 않습니다(오탐).

## 5. 재생 엔진 기타 (MED)

- `rebuildPlayer()`: 디코더를 바꿀 때 `DefaultTrackSelector` 파라미터를 새 플레이어로 옮깁니다. 선택한 오디오·자막 트랙과 자막 끔 상태가 유지됩니다.

## 6. TalkBack 접근성 (HIGH)

**문제:** 영상 표면 전체가 raw `pointerInput`이라 스크린 리더로는 아무것도 할 수 없었습니다. 시크바에도 설명이 없었습니다(lint의 미사용 문자열 `player_seek`가 이 증거).

**수정 (`PlayerScreen.kt`)**
- 영상 표면에 시맨틱을 추가했습니다.
  - 설명: "동영상: 제목"
  - 클릭 동작: 컨트롤 표시/숨김
  - 커스텀 액션: 재생/일시정지, N초 뒤로, N초 앞으로. N은 더블탭 탐색 설정값을 따릅니다.
- 시크바
  - `contentDescription`("탐색")과 `stateDescription`("5:00 중 1:23")을 추가했습니다.
  - 터치 영역을 32dp에서 **48dp**로 늘렸습니다. 보이는 트랙 두께는 그대로입니다.
- 재생/이전/다음 버튼: `Role.Button`과 버튼 단위 설명을 붙였습니다. 버퍼링 중에도 설명이 유지됩니다.
- 스크럽하는 동안 컨트롤이 자동으로 숨지 않게 했습니다(`scrubbing` 키 추가).
- 새 문자열(EN/KO): `player_a11y_video`, `player_a11y_toggle_controls`, `player_a11y_position`, plurals `player_a11y_rewind`/`player_a11y_forward`

## 7. lint 오류 정리

| 오류 | 개수 | 수정 |
|---|---|---|
| `UnsafeOptInUsageError` (media3 `@UnstableApi`) | 66 | `app/lint.xml`에 media3가 문서화한 모듈 단위 opt-in 설정을 추가했습니다. Kotlin의 `@file:OptIn`은 androidx `RequiresOptIn` 검사를 만족시키지 못합니다(컴파일러도 "no effect" 경고를 냄). |
| `NewApi` `windowLayoutInDisplayCutoutMode` | 1 | `values-v27/themes.xml`로 분리했습니다. |
| `MissingTranslation` `app_name` | 1 | `translatable="false"`를 붙였습니다. |
| `PropertyEscape` `local.properties` | 1 | `C\:`로 이스케이프했습니다. 로컬 파일이라 저장소에는 영향이 없습니다. |

## 테스트 추가 (`InterpPolicyTest.kt`, 6개)

- 발열 상태별 모드 상한 매핑
- 상한이 적용된 실제 적용 모드. 상한이 사용자 선택보다 높게 올리지 않는지 확인합니다.
- 기본 상한일 때 기존 동작 유지(compute가 없으면 BLEND)
- 대체 사유 `thermal` 표시
- `blendProgress`의 배속 보정과 잘못된 배속 처리
- `FrameGeometry.of`의 회전별 가로·세로 교환

## 실기기 확인 필요 (단위 테스트로는 검증 불가)

1. 백그라운드 재생 중 잠금화면·알림 미디어 카드에 제목과 이전/재생/다음이 뜨는지, 블루투스 이어폰 버튼이 동작하는지 확인
2. 백그라운드 재생 중 전화나 다른 앱 음악 재생 시 일시정지되는지 확인
3. 설정에서 디코더를 전환한 뒤 선택한 자막·오디오 트랙이 유지되는지 확인
4. TalkBack 켜고: 영상 표면 두 번 탭으로 컨트롤 토글, 로터(동작 메뉴)에서 앞/뒤로 탐색, 시크바 볼륨키 조절 확인
5. 회전 메타데이터가 있는 세로 영상에서 보간 모드를 켜고 첫 프레임이 틀어지지 않는지 확인
6. 앱을 빠르게 나갔다 들어오기를 반복해도 크래시가 없는지 확인

## 8. 보간 모드 선택 바 + 제스처 안내 (2차 작업)

**보간 모드 선택 바** (`PlayerScreen.kt` `InterpolationModeBar`)
- 하단 컨트롤 도크에 끄기 / 블렌드 / 모션 3단 선택 바를 항상 표시합니다. 디자인 스터디 "Confidence Overlay"(B안)를 따랐습니다.
  - 각 버튼은 `Role.RadioButton`이고 터치 영역은 48dp 이상입니다.
  - 선택하면 즉시 적용되고 설정에도 저장됩니다.
- 보간이 켜져 있으면 아래에 확인 줄이 붙습니다: "요청 모션 · 실제 경로 블렌드 · 중간 128".
  - 대체 사유가 있으면 함께 표시합니다(예: 발열로 제한됨).
  - 실제로 보간 중이면 점이 강조색으로 바뀝니다.
  - TalkBack에는 live region으로 공지됩니다.
- 기존 상단 보간 아이콘(탭·길게 누르기 메뉴)은 그대로 유지했습니다.

**제스처 안내** (`GestureGuide`)
- 처음 영상을 재생할 때 한 번 표시됩니다. 왼쪽 / 가운데 / 오른쪽 / 어디서나 영역별로 두 번 탭, 밀기, 길게 누르기 동작을 안내합니다.
  - 초 수와 배속 값은 현재 설정을 그대로 씁니다.
- "확인"이나 뒤로가기로 닫으면 `gestureGuideSeen` 설정이 저장돼서 다시 뜨지 않습니다.
  - DataStore 값을 읽기 전에는 표시하지 않으므로, 기존 사용자에게 안내가 잠깐 깜빡이지도 않습니다.
- 더보기 → "제스처 안내"로 언제든 다시 열 수 있습니다.
- `UserPrefs.gestureGuideSeen` 필드와 DataStore 키 `gesture_guide_seen`을 추가했습니다.
- 새 문자열 20개를 EN/KO 모두 추가했습니다.

검증: 빌드 성공, 유닛 테스트 23/23, lint 오류 0. SM-F971N(Android 17 / SDK 37)에 `adb install -r`로 설치했고, 실행 후 크래시가 없음을 확인했습니다.

## 실기기 테스트 시나리오

준비: 로컬 영상 2개 이상(재생목록 테스트용), 가능하면 세로(회전 메타데이터) 영상 1개와 외부 자막(.srt) 1개, 블루투스 이어폰.

| # | 영역 | 절차 | 기대 결과 |
|---|---|---|---|
| 1 | 제스처 안내 | 첫 영상 재생 | 안내가 자동으로 뜸. 확인 후 다른 영상을 재생해도 다시 안 뜸 |
| 2 | 제스처 안내 | 더보기 → 제스처 안내 / 안내 중 뒤로가기 | 다시 열림 / 플레이어를 나가지 않고 안내만 닫힘 |
| 3 | 제스처 동작 | 안내 문구대로 좌·우 두 번 탭, 좌 밀기, 우 밀기, 길게 누르기, 좌우 밀기 | 뒤로/앞으로 탐색, 밝기, 음량, 배속, 탐색이 각각 동작 |
| 4 | 모드 바 | 끄기→블렌드→모션 선택 | 즉시 전환, 상단 아이콘 라벨도 같이 바뀜, 재시작 후에도 유지 |
| 5 | 모드 바 확인 줄 | 모션 선택 후 몇 초 재생 | "실제 경로 모션", 중간 프레임 수 증가 |
| 6 | 확인 줄 대체 | 배속 1.5× 설정 | 실제 경로가 끄기로 표시되고 점이 회색이 됨 (0.9~1.1배속에서만 보간) |
| 7 | 스크럽 | 시크바를 천천히 3초 이상 드래그 | 드래그 중 컨트롤이 사라지지 않음 |
| 8 | 백그라운드 재생 | 설정에서 백그라운드 재생 켬 → 재생 | 알림 권한 요청이 화면 안에서 1회 뜸 |
| 9 | MediaSession | 재생 중 홈 → 잠금화면 / 알림 패널 | 제목과 이전·재생·다음 컨트롤이 표시되고 동작함 |
| 10 | 블루투스 | 이어폰 재생/정지 버튼, 다음 곡 버튼 | 플레이어가 반응함 |
| 11 | 오디오 포커스 | 백그라운드 재생 중 다른 앱에서 음악 재생 / 전화 수신 | 플레이어가 일시정지됨 |
| 12 | FGS 경합 | 재생 중 홈 ↔ 앱 복귀를 빠르게 5~10회 반복 | 크래시 없음, 복귀 시 알림 사라짐 |
| 13 | 알림 정지 | 알림의 정지 버튼 | 재생이 멈추고 알림이 사라짐 |
| 14 | 트랙 유지 | 자막 트랙 선택(또는 자막 끔) → 설정에서 디코더 변경 → 복귀 | 선택한 자막 상태가 유지됨 |
| 15 | 회전 영상 | 세로 영상 + 블렌드/모션 모드 | 첫 프레임부터 방향과 비율이 정상 |
| 16 | TalkBack | TalkBack 켬 → 영상 영역 포커스 | "동영상: 제목" 낭독, 두 번 탭으로 컨트롤 토글 |
| 17 | TalkBack | 영상 영역에서 동작 메뉴(세 손가락 탭 등) | 재생/일시정지, N초 뒤로·앞으로 동작 |
| 18 | TalkBack | 시크바 포커스 후 볼륨키 | "탐색, 5:00 중 1:23" 낭독, 위치 조절 |
| 19 | TalkBack | 모드 바 포커스 | 각 버튼이 "선택됨/선택 안 됨" 라디오 버튼으로 읽힘 |
| 20 | 폴더블 | 커버 화면 ↔ 메인 화면 전환하며 재생 | 도크와 모드 바가 잘리지 않음, 재생 유지 |
| 21 | PiP | 재생 중 홈(자동 PiP 켜짐) | PiP 전환, 복귀 시 정상 |

발열 상한(모션→블렌드→끄기)은 인위적으로 재현하기 어렵습니다. `adb shell cmd thermalservice override-status 2`(MODERATE) / `3`(SEVERE)로 확인하고, `adb shell cmd thermalservice reset`으로 되돌리세요. 기기나 OS에 따라 지원하지 않을 수 있습니다.

## 9. lint 경고 정리 (3차 작업): 32개 → 6개

| 경고 | 조치 |
|---|---|
| `PictureInPictureIssue` | `MainActivity`: API 31 이상에서 `setAutoEnterEnabled` + `setSeamlessResizeEnabled` + `setSourceRectHint`(맞춤 영상 영역)를 적용했습니다.<br>`ShellBridge`에 변경 알림 훅을 추가해서 재생 상태·영상 크기가 바뀔 때마다 PiP 파라미터를 갱신합니다(필드명은 유지).<br>API 30 이하는 기존 `onUserLeaveHint` 방식을 그대로 씁니다. |
| `OldTargetApi` | `targetSdk` 35 → 36으로 올렸습니다.<br>API 36은 대형 화면(폴드 메인 화면)에서 방향 고정을 무시하기 때문에, 매니페스트에 `PROPERTY_COMPAT_ALLOW_RESTRICTED_RESIZABILITY`를 추가해 기존 방향 고정 설정을 유지했습니다. |
| `GradleDependency` / `NewerVersionAvailable` (11) | activity 1.13.0, core 1.18.0, lifecycle 2.10.0, navigation 2.9.8, datastore 1.2.1, coroutines 1.11.0으로 올렸습니다. |
| `ModifierParameter` (4) | 기본값을 `Modifier`로 바꾸고, 기본값에 의존하던 호출부 3곳에 `fillMaxSize()`를 명시했습니다(동작 동일). |
| `SwitchIntDef` | `play()`에 `STATE_BUFFERING`/`STATE_READY` 분기를 명시했습니다. |
| `UnusedQuantity` (2) | 한국어 plurals의 `one` 항목을 제거했습니다. |
| `ObsoleteSdkInt` (2) | `GrokPlayerApp`의 SDK 26 체크를 제거하고, `mipmap-anydpi-v26`을 `mipmap-anydpi`로 옮겼습니다. |
| `UnusedResources` (5) | 미사용 색 3개, `lib_title`, `player_repeat`(EN/KO)를 제거했습니다. |
| `IconLauncherShape` | `ic_launcher_art.png`의 바깥 검정 배경을 투명하게 바꿨습니다. 적응형 아이콘 배경이 원래 검정이라 보이는 모습은 같습니다. |
| `MonochromeLauncherIcon` (2) | Android 13 이상 테마 아이콘용 `ic_launcher_monochrome.xml`(화면 테두리 + 재생 + 진행 바 실루엣)을 추가했습니다. |
| `InlinedApi` | `THREAD_PRIORITY_VIDEO`를 API 28 분기로 감싸고, 그 아래에서는 같은 값(-10)을 씁니다. |
| `UseKtx` | `Uri.parse`를 `toUri()`로 바꿨습니다. |

**남은 6개:** core 1.19.1, lifecycle 2.11.0, navigation 2.10.2로 올리라는 제안입니다. 이 버전들은 **AGP 9.1 이상 + compileSdk 37**을 요구해서(AAR 메타데이터 검사 실패로 확인), 현재 툴체인(AGP 8.13 / compileSdk 36.1)과 호환되는 최신 버전까지만 올렸습니다. AGP 9 전환은 별도 작업입니다.

## 10. 실기기 피드백 반영 (3차 작업)

- **컨트롤 때문에 영상 크기가 바뀌던 문제:** 하단 컨트롤을 영상 아래 공간(Column)에서 영상 위에 겹치는 오버레이로 바꿨습니다. 탭해도 영상 크기가 변하지 않습니다.
  - 도크 배경은 반투명 그라데이션입니다.
  - 도크의 빈 곳을 탭해도 컨트롤이 닫히지 않습니다.
- **가운데 두 번 탭:** 재생/일시정지를 토글하고, 화면 중앙에 재생/일시정지 아이콘이 0.6초 표시됩니다. 좌·우 1/3 영역의 두 번 탭은 기존처럼 탐색입니다. 제스처 안내에도 추가했습니다.
- **모드 바 fps 표시:** "요청/실제 경로/중간 N" 문구 대신 `원본 24 fps → 60 fps`(원본 → 화면 출력)를 크게 보여줍니다.
  - 출력 fps = 원본 fps + 초당 생성 프레임 수(1초마다 중간 프레임 카운터 차이로 계산)이고, 화면 주사율을 넘지 않게 제한합니다.
  - 오른쪽에 상태("모션 · 초당 36프레임 생성" / "보간 안 됨: 발열로 제한됨" / "대기 중")와 화면 Hz를 표시합니다.
  - 보간이 꺼져 있으면 "원본 24 fps · 보간 꺼짐"만 보여줍니다.

## 11. 실기기 피드백 반영 (4차 작업)

- **재생 정보(HUD)에 실제 출력 fps 추가:** 기존 "GL 렌더링 fps"는 초당 EGL swap 횟수, 즉 화면 주사율이라 같은 프레임을 반복한 것도 셌습니다.
  - GL 엔진이 매 swap마다 표시한 그림이 무엇인지(원본 프레임 일련번호 또는 생성 프레임의 쌍+혼합 비율) 기록해서, 직전과 다른 그림일 때만 1초 창에서 셉니다(`InterpStats.displayedFps`).
  - HUD는 이제 `원본 fps` / `출력 fps (실제 프레임)` / `GL 갱신/초 (화면 주사율)` 세 줄로 표시하고, 대체 사유는 읽을 수 있는 문구로 보여줍니다.
- **8장의 하단 보간 모드 선택 바와 fps 표시를 제거했습니다.** 설정의 재생 정보와 상단 보간 버튼으로 대신합니다. 관련 문자열도 정리했습니다.
- **라이브러리의 이어보기 카드를 제거했습니다.** 영상별 진행 바와 재생 시 이어보기 동작은 그대로입니다.

## 12. 디자인 개선 10항목 (5차 작업)

| # | 항목 | 내용 |
|---|---|---|
| 1 | 전환 애니메이션 | 상단 바는 위에서, 하단 도크는 아래에서 페이드+슬라이드(160~240ms)로 나타나고 사라집니다.<br>시트는 세로에서 아래→위로, 가로에서 오른쪽→왼쪽으로 슬라이드합니다. 보간 메뉴는 페이드입니다. 닫힐 때도 내용이 유지된 채 애니메이션됩니다. |
| 2 | 상단 바 정리 | 상단에는 뒤로 / 제목 / 잠금 / 더보기만 남겼습니다.<br>보간·배속·화면비·자막은 하단 도크의 **라벨 칩**("모션", "1배", "맞추기", "자막")으로 옮겼고, 기본값이 아니면 강조색으로 표시합니다.<br>길게 누르기로만 열리던 숨은 메뉴는 없앴고, 칩을 누르면 바로 해당 시트가 열립니다. |
| 3 | 가로 모드 얇은 도크 | 가로에서는 `이전·재생(48dp)·다음 │ 시크바 │ 아이콘 칩 4개 │ 반복`을 **한 줄**로 배치합니다. 세로는 칩 줄 + 시크바 + 큰 재생 버튼(68dp)입니다. |
| 4 | 탐색 피드백 | 드래그 탐색 중 `1:23` 아래에 이동량 `+0:32` / `−0:15`를 표시합니다.<br>두 번 탭 탐색은 탭한 쪽의 반원 물결과 ⏩/⏪ 아이콘으로 표시합니다.<br>두 번 탭 뒤 0.7초 안에 같은 쪽을 한 번씩 더 탭하면 계속 탐색되고 +10 → +20 → +30초로 누적 표시됩니다. |
| 5 | 가로 사이드 패널 | 배속·화면비·자막·이퀄라이저·더보기 시트와 보간 메뉴를 가로에서는 오른쪽 380dp 패널로 띄웁니다. |
| 6 | 넓은 화면 | 라이브러리 그리드 열 수: 600dp 미만 2 / 600dp 이상 3 / 840dp 이상 4 / 1100dp 이상 5.<br>목록형·폴더 목록은 840dp 폭으로 가운데 정렬하고, 설정 화면은 최대 720dp입니다.<br>앱에 하단 탭 내비게이션이 없어서 내비게이션 레일은 적용 대상이 아닙니다. |
| 7 | 디자인 토큰 | 공용 `GrokChoiceChip`(20dp pill, 최소 48dp 높이)으로 플레이어·설정 칩을 통일했습니다. 동작형 칩("A 지점" 등)은 `Role.Button`입니다.<br>하드코딩된 버튼 글자색을 `OnAccent`/`OnAccentWarm` 토큰으로 바꿨고, `ArrowBack`/`VolumeUp`/`Sort`/`ViewList`는 AutoMirrored로 바꿨습니다. |
| 8 | 오류 화면 | 실패한 영상 제목과 "라이브러리로" / "다시 시도" 버튼을 표시합니다.<br>디코더 오류(코드 4001~4005)이고 소프트웨어 디코더가 아니면 설명과 함께 **"소프트웨어 디코더로 재시도"** 버튼이 나옵니다(`PlayerUiState.errorCode` 추가). |
| 9 | 자막 스타일 | 설정 → 자막: 글자 크기(75~200%, 시스템 자막 배율에 곱함), 위치(낮게/중간/높게), 배경 상자(반투명 검정 위 흰 글자). |
| 10 | Material You | 설정 → 화면 → "배경화면 색상"(Android 12+, 기본 꺼짐). 강조색과 따뜻한 색만 배경화면에서 가져오고, 배경은 어두운 시네마 팔레트를 유지합니다.<br>`Accent` 등 토큰을 스냅샷 상태로 바꿔서 Canvas 그림까지 즉시 반영됩니다. |

추가 수정
- 외부 앱에서 연 `content://` 영상의 제목이 숫자 ID("83016")로 나오던 문제: 파일 표시 이름을 조회해서 씁니다.
- 길이를 알 수 없는 영상: 비활성 슬라이더 대신 얇은 트랙과 `--:--`를 표시합니다.
- 화면비 순환 힌트(`player_aspect_mode_hint`)와 `HoldIconButton` 등 쓰지 않게 된 코드를 정리했습니다.

검증: 빌드 성공, 유닛 테스트 23/23, lint 오류 0(경고 6은 AGP 9 필요 항목). 기기에서 세로 플레이어 화면 캡처로 칩·시크바·재생 버튼 배치를 확인했고, MediaSession이 활성 상태(`dumpsys media_session`: PLAYING, active=true)인 것도 확인했습니다. 가로 레이아웃, 애니메이션, 폴드 메인 화면, Material You는 실기기에서 직접 확인이 필요합니다.

## 남은 항목 (이번 범위 밖)

- lint 경고 6개: 최신 androidx 버전 적용에 AGP 9.1 + compileSdk 37 전환 필요
- Kotlin 경고: `@file:OptIn(UnstableApi::class)` 무효 경고(lint.xml로 대체됐으므로 제거 가능), AutoMirrored 아이콘 전환
- 외부 앱에서 연 `content://` 영상은 앱 프로세스 종료 후 이어보기가 안 됩니다. 가져오기나 복사 기능이 필요한 설계 이슈입니다.
- 모션 추정 개선: 양방향 매칭, 피라미드 탐색, 장면 전환 감지, MV 쌍선형 보간
- UI: 태블릿/폴더블 전용 레이아웃(WindowSizeClass), `ChoiceChip` 통합


## 13. 탐색 썸네일 미리보기 (6차 작업)

- 새 파일 `ui/player/SeekThumbnails.kt`: `MediaMetadataRetriever`로 탐색 위치의 가장 가까운 키프레임(`OPTION_CLOSEST_SYNC`)을 디코딩한다. 직렬 IO 레인 1개에서만 동작하고, 1초 단위로 반올림한다. `collectLatest`로 빠르게 드래그할 때는 중간 위치를 건너뛰며, 최근 32장은 LRU로 캐시한다.
- API 27 이상은 `getScaledFrameAtTime`으로 바로 축소하고, API 26은 원본 프레임을 받아 축소한다.
- 로컬 미디어(`file`/`content`)만 지원한다. 스트리밍 URL이거나 열 수 없는 파일(권한 만료, 미지원 컨테이너)이면 썸네일 없이 기존처럼 시각만 표시한다.
- `PlayerUiState.mediaUri` 추가. 제스처 드래그와 시크바 드래그 모두 가운데 탐색 표시에 썸네일이 붙는다(세로 최대 176x132dp, 가로 최대 208x117dp, 영상 비율 유지).
- 다음 프레임을 디코딩하는 동안에는 직전 썸네일을 유지해서 깜빡이지 않는다.

**확인 필요:** 썸네일이 드래그를 따라오는 속도, 세로 촬영 영상의 썸네일 방향, 긴 4K/HEVC 파일에서의 반응 속도.

- (7차) 정확한 프레임으로 변경: 위치마다 먼저 키프레임(빠름)을 보여주고, 이어서 `OPTION_CLOSEST`로 그 위치의 정확한 프레임을 디코딩해 교체한다. 손가락이 이미 다른 위치로 옮겨갔으면 정확한 프레임 디코딩은 건너뛴다. 반올림 단위는 1초에서 0.25초로 줄였고, 캐시는 정확한 프레임만 저장한다.

## 14. MX식 디자인 개편 (7차 작업, 2026-09-27)

근거: `design-review/mockups.html`(A안 채택), 에뮬레이터 캡처, MX Player·VLC·Just Player 비교.

**디자인 기준값** — `ui/theme/Tokens.kt`: 간격 4·8·12·16·24·32, 모서리 4·8·12·16·28, 영상 위 색(흰색 + 검정 스크림 60% / 알약 55%), 애니메이션 150/120/250ms. 새 화면 코드는 글자 크기를 직접 쓰지 않고 `MaterialTheme.typography`만 사용.

**플레이어** (`PlayerScreen.kt` 2,278줄 → `PlayerScreen` / `PlayerChrome` / `PlayerOverlays` / `PlayerSheets`)
- 타임라인: M3 슬라이더 → 전용 `VideoTimeline`(3dp 선, 끌 때 4dp, 손잡이 12→18dp, 48dp 터치, TalkBack 조작 가능). 가로 화면 폭 42% → 80%. 오른쪽 시간 탭 → 남은 시간.
- 가로 A안: 타임라인 한 줄 + [잠금·회전] | [이전·재생·다음] | [보간 끔·1×·맞춤]. 세로: 칩 줄 → 타임라인 → 잠금·이전·재생·다음·회전.
- 흰 아이콘, 원형 배경은 재생 버튼만. 영상 위 주황 제거. 상단: 뒤로·제목(확장자 제거)·오디오/자막·더보기.
- 회전 버튼(이번 재생에만 가로/세로 고정, 토스트 안내). 반복은 더보기로 이동.
- 잠금: 해제 버튼이 왼쪽 아래에 2.5초 보였다 사라지고, 화면을 누르면 다시 나타남.
- 제스처 표시 통일: 밝기·볼륨에 숫자, 2배속은 상단 가운데 알약(배경 있음), 탐색 카드(썸네일·시각/길이·이동량), 두 번 탭은 반원 + 흐르는 화살표.
- **버그 수정**: 손가락이 움직이는 동안 썸네일이 안 뜨던 문제(`collectLatest`가 진행 중 디코딩을 매번 버림) → 빠른 키프레임은 `conflate`, 정확한 프레임은 150ms 멈췄을 때만.
- 패널: 닫기 글자 → X 아이콘, 더보기 = 아이콘 그리드 + 상태(재생 정보·이퀄라이저·수면·A-B·반복·화면 방향·PiP·제스처 안내), 속도 = 0.05 단위 슬라이더 + ± + 프리셋 + 기본값, 트랙 = "트랙 1 · 모노 · AAC / 언어 미상", 보간 메뉴도 같은 패널로 통일, 하위 패널에 더보기로 돌아가는 뒤로 버튼.
- HUD 줄 높이 수정(11sp 글자가 24sp 줄 → 15sp), HUD·잠금·오류 패널을 safeDrawing 인셋으로 통일, 오류 화면 버튼은 M3 버튼.
- `MainActivity.enterPipNow()` 추가(더보기 → PiP).

**라이브러리**
- 칩 5개 → 탭 2개(폴더 | 전체 영상, 기본 폴더) + 상단 보기 전환 아이콘 + ⋮(파일 열기·주소 열기·폴더 경로로 보기·새로고침·설정).
- "My videos / Pick up where you left off…" 제목과 "All videos" 머리글 삭제 → "폴더 3개 / 영상 4개 · 정렬" 한 줄.
- 폴더 행: 최신 영상 썸네일 + 폴더 배지, "영상 2개 · 196 MB", NEW 개수, 누르면 폴더 안으로(뒤로가기로 복귀).
- 영상: 카드 배경 제거, 확장자 제거 + `_`·`-`·`.`에서 줄바꿈, "폴더 · 1080p · 98 MB", NEW 점(재생한 적 없고 7일 이내), 이어보기 선.
- 별도 폴더 화면(`FolderBrowserScreen.kt`)과 라우트 삭제, 주소 입력은 M3 AlertDialog.

**설정**: 상단 제목 "설정", 선택 칩은 FlowRow + 새 칩 규격(8dp, 보라 틴트), 정보 카드에 버전 표시.

**검증**: `assembleDebug` 성공, 유닛 테스트 28개 통과(신규 `MediaNamesTest` 3 · `PlayerLabelsTest` 2), lint 오류 0 / 경고 6(기존 의존성 버전). 에뮬레이터(Pixel 8, API 34)에서 라이브러리 5화면, 플레이어 세로·가로, 패널 3종, 2배속·드래그 탐색(움직이는 중 썸네일 표시) 캡처로 확인.

**실기기 확인 필요**: 폴드 커버/메인 화면에서 가로 도크 배치, 회전 버튼, 잠금 해제 버튼 재표시, 더보기 → PiP, 드래그 중 썸네일 반응 속도.

**하지 않은 것**: 세로 패널의 드래그 핸들(대신 X 버튼으로 통일), 트랙 패널의 "자막 스타일" 바로가기(설정에 있음).


### 14-1. 코드 리뷰 반영 (독립 리뷰어, 결과 FAIL → 수정)

| 구분 | 위치 | 문제 | 수정 |
|---|---|---|---|
| 결함 | `PlayerChrome.kt` VideoTimeline | 끄는 도중 제스처가 취소되면(회전으로 레이아웃 교체 등) `scrubbing`이 true로 남아 미리보기가 화면에 고정됨 | try/finally, 취소 시 `onScrubCancel`(탐색 없이 해제) |
| 결함 | `LibraryScreen.kt` | 열어 둔 폴더가 새로고침 후 사라지면 "영상 0개"가 표시되고, 폴더가 다시 생기면 몰래 다시 열림 | 로드 후 없는 폴더 id 초기화, 개수는 0보다 클 때만 사용 |
| 위험 | `PlayerScreen.kt` 잠금 | TalkBack에서는 잠금 해제 버튼이 사라진 뒤 다시 불러올 방법이 없음 | 잠금 화면에 "화면 잠김" 설명과 클릭 동작(해제 버튼 다시 표시) 추가 |
| 위험 | `LibraryScreen.kt` 주소 입력 | 대화상자 밖에서 포커스를 요청해 키보드가 자동으로 뜨지 않음 | 포커스 요청을 대화상자 안으로 이동 |
| 선택 | `PlayerScreen.kt` 방향 | 플레이어를 나갈 때 항상 SENSOR로 되돌려 시스템 회전 잠금을 무시 | 들어올 때의 방향으로 복원, 내가 건 잠금일 때만 되돌림 |
| 선택 | `PlayerScreen.kt` 뒤로가기 | 더보기 하위 패널에서 뒤로가기를 누르면 전부 닫힘 | 더보기로 돌아감 |
| 선택 | `PlayerSheets.kt` 선택 행 | TalkBack이 선택된 항목을 알 수 없음 | `selectable(selected)` 사용 |
| 선택 | `SeekThumbnails.kt` | 다음 탐색 때 이전 썸네일이 잠깐 보임 | 탐색이 끝나면 이미지 초기화 |

검증: `assembleDebug` 성공, 유닛 테스트 28개 통과, lint 오류 0 / 경고 6(기존 의존성).


## 15. 숨김 폴더 보기 (8차 작업, 2026-09-28)

Android의 MediaStore는 이름이 `.`으로 시작하는 폴더, `.nomedia`가 있는 폴더, `.`으로 시작하는 영상 파일을 목록에 넣지 않는다. 그래서 켜고 끌 수 있는 "숨김 폴더 보기" 옵션을 추가했다.

| 항목 | 내용 |
|---|---|
| 켜는 곳 | 라이브러리 ⋮ 메뉴 "숨김 폴더 보기"(체크 표시), 설정 → 라이브러리 스위치. 같은 설정값(`show_hidden`)을 쓴다 |
| 권한 | Android 11+: `MANAGE_EXTERNAL_STORAGE`("모든 파일 접근"). 켤 때 안내 대화상자 → 시스템 설정 화면. 권한이 실제로 허용된 뒤에만 설정이 켜진다. Android 10: `requestLegacyExternalStorage`, 9 이하: 기존 저장소 읽기 권한 |
| 스캔 | `data/HiddenVideoScanner.kt`. 모든 저장소 볼륨을 직접 탐색(깊이 16, `Android/data`·`Android/obb` 제외). MediaStore 결과와 경로+파일명으로 중복 제거 |
| 메타데이터 | 파일마다 `MediaMetadataRetriever`로 길이·해상도를 읽음(동시 4개, 경로+수정시각 기준 메모리 캐시) |
| 폴더 묶음 | bucket id를 MediaStore와 같은 방식(소문자 경로 해시)으로 만들어, 일반 폴더 안의 숨김 파일은 그 폴더에 합쳐진다 |
| 재생 | `file://` URI로 재생·이어보기·썸네일 |
| 테스트 | `HiddenVideoScannerTest` 2개(숨김 판정, Android/data 제외). 빌드 성공, 테스트 30개 통과, lint 오류 0·경고 6(기존 의존성) |

실기기 확인 필요: 권한 화면 이동과 복귀 후 자동 켜짐, `.nomedia` 폴더 영상 표시, 끄면 다시 사라지는지, 파일이 많을 때 새로고침 시간.

주의: `MANAGE_EXTERNAL_STORAGE`는 Play 스토어 배포 시 별도 심사가 필요한 권한이다. 개인 설치(사이드로드)에는 영향 없다.


## 16. "연결 프로그램"에 GrokPlayer 표시 (9차 작업, 2026-09-28)

기존에는 `video/*`로 표시된 영상만 받았다. 파일 관리자·브라우저가 다른 형식으로 보내는 경우까지 받도록 매니페스트 필터를 늘리고, 공유(SEND)로도 열 수 있게 했다.

| 들어오는 요청 | 이전 | 이후 |
|---|---|---|
| `video/mp4` 등 `video/*` (갤러리·파일 관리자) | O | O |
| `application/x-matroska`, `application/mp4`, `application/ogg` | X | O |
| HLS(`application/x-mpegurl` 등)·DASH 스트림 | X | O |
| `application/octet-stream` 로컬 파일(mkv/ts를 이렇게 보내는 파일 관리자) | X | O (http는 제외) |
| MIME 없이 확장자만 있는 파일/URL (`.mkv`, `.mp4`, `.m3u8` 등 20종, Android 12+) | X | O |
| 공유 → GrokPlayer (`ACTION_SEND video/*`) | X | O |
| 일반 웹페이지, http 바이너리 파일 | X | X (의도대로 안 뜸) |

확인: 폰(SM-F971N)에 설치한 뒤 `cmd package query-activities`로 위 요청을 모두 조회해 표의 결과를 확인. 실행 후 크래시 없음. 빌드 성공, 테스트 30개 통과, lint 오류 0·경고 6(기존 의존성).

참고: 시스템에 기본 앱이 지정돼 있으면 선택 창 없이 그 앱이 바로 열린다(현재 폰은 기본 앱 없음). 갤러리 앱 중에는 영상을 자체 뷰어로 먼저 재생하는 것이 있어, 그런 앱에서는 앱 안의 "다른 앱으로 열기"류 메뉴를 거쳐야 선택 창이 뜬다(삼성 갤러리의 메뉴 이름은 확인하지 못함).
