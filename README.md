# GrokPlayer

[English](#english) | [한국어](#한국어)

## English

GPU-accelerated frame interpolation for Android video playback. Media3 (ExoPlayer) handles playback, and low-frame-rate videos (for example 24 fps) can be blended or motion-interpolated to match the display refresh rate. There is no server, no account, and no ads or analytics SDK.

> **First thing to do:** The default branch is still `initial-import`. Follow [`TODO_MAIN_BRANCH.md`](TODO_MAIN_BRANCH.md) to switch it to `main`.

### Inspiration

GrokPlayer is a hobby project inspired by MX Player. The foundation was built with Grok, and the app was then finished with other AIs, which is why it is called GrokPlayer.

It is an independent app and is not affiliated with, endorsed by, or connected to MX Player, xAI, or Grok. Those names are trademarks of their respective owners.

### Features

- **Library:** Folders / all-videos tabs, search, sort, grid or list view, resume-progress indicators, and a toggle for hidden folders (dot folders and `.nomedia`)
- **Player:** Slim timeline with seek thumbnails, double-tap cumulative seeking, brightness / volume / playback-speed gestures, lock and rotation lock, audio and subtitle tracks, subtitle styling, speed and aspect ratio, A-B repeat, sleep timer, equalizer
- **Frame interpolation:** Off / blend / motion, target fps, automatic downshift when the device overheats, audio sync compensation for interpolation latency, and a playback-info HUD that shows source and output fps
- **System integration:** MediaSession (lock screen and Bluetooth controls), background playback, automatic PiP, audio focus, open via "Open with" or Share, TalkBack, Material You, foldable display support
- **Languages:** English, Korean

A full feature list, permissions, and threat analysis are in [`APP_REPORT.md`](APP_REPORT.md).

### Requirements

| Item | Version |
|---|---|
| Android | 8.0 (API 26) or later, targetSdk 36 |
| Build | Android Studio (bundled JBR 17) or JDK 17, Android SDK 36 |
| Gradle | Wrapper included (AGP 8.13, Kotlin 2.2) |

Frame interpolation requires OpenGL ES 3.0 or later. On devices that do not support it, the app plays video normally without interpolation.

### Build

```powershell
# Windows, Android Studio의 JBR을 쓰는 경우
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

.\gradlew.bat assembleDebug        # APK: app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat testDebugUnitTest    # 유닛 테스트
.\gradlew.bat lintDebug            # lint
```

On macOS/Linux, use `./gradlew`. Android Studio creates `local.properties` (SDK path) the first time you open the project.

### Install

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`-r` updates the app while keeping existing data (settings and resume positions). The repository does not include release signing configuration.

### Project structure

```
app/src/main/java/com/grokplayer/
├─ data/        MediaStore 목록, 숨김 폴더 스캐너, 설정·이어보기 저장
├─ domain/      공용 모델
├─ player/      PlayerEngine(ExoPlayer, MediaSession), 백그라운드 서비스, 오디오 지연 보정
├─ interp/      프레임 보간(EGL/GLES 엔진, 셰이더, 모션 추정, 발열 제한)
└─ ui/          library, player, settings, theme, components
```

### Permissions

| Permission | Purpose |
|---|---|
| Read videos (`READ_MEDIA_VIDEO` and related) | Library listing |
| All-files access (`MANAGE_EXTERNAL_STORAGE`) | Requested only when hidden-folder viewing is turned on |
| Notifications, foreground service | Background playback |
| Internet | Playback of streaming URLs the user opens |

### Docs

- [`APP_REPORT.md`](APP_REPORT.md): features, permissions, threat and risk analysis, quality status
- [`FIX_REPORT.md`](FIX_REPORT.md): per-round change log and test scenarios
- [`FRAME_INTERPOLATION_REPORT.md`](FRAME_INTERPOLATION_REPORT.md): interpolation status HUD design
- [`TODO_MAIN_BRANCH.md`](TODO_MAIN_BRANCH.md): required work to switch the default branch to `main`

### Status

Version 1.0.0. The project builds successfully, 30 unit tests pass, and lint reports 0 errors (6 warnings are dependency versions that need an AGP 9 upgrade). Verified running on SM-F971N (Android 17); per-feature checks on a real device are still in progress.

## 한국어

GPU 프레임 보간을 지원하는 Android 영상 플레이어입니다. 재생은 Media3(ExoPlayer)가 맡고, 저프레임 영상(예: 24fps)을 화면 주사율에 맞춰 블렌드 또는 모션 보간으로 부드럽게 보여줍니다. 서버, 계정, 광고·분석 SDK는 없습니다.

> **먼저 할 일:** 기본 브랜치가 아직 `initial-import`입니다. [`TODO_MAIN_BRANCH.md`](TODO_MAIN_BRANCH.md)를 따라 `main`으로 바꿔 주세요.

### 오마주

GrokPlayer는 MX Player를 오마주한 취미 프로젝트입니다. 기초는 Grok으로 다지고, 이후 다른 AI로 완성해서 GrokPlayer라는 이름을 붙였습니다.

MX Player, xAI, Grok과는 제휴·후원·협력 관계가 없으며, 해당 이름은 각 상표권자의 상표입니다.

### 주요 기능

- **라이브러리:** 폴더 / 전체 영상 탭, 검색, 정렬, 그리드·목록 전환, 이어보기 진행 표시, 숨김 폴더(`.` 폴더·`.nomedia`) 보기 On/Off
- **플레이어:** 얇은 타임라인과 탐색 썸네일, 두 번 탭 누적 탐색, 밝기·볼륨·배속 제스처, 잠금·회전 고정, 오디오/자막 트랙, 자막 스타일, 배속·화면비, A-B 반복, 수면 타이머, 이퀄라이저
- **프레임 보간:** 끄기 / 블렌드 / 모션, 목표 fps 선택, 발열 시 자동 하향, 보간 지연만큼 오디오 동기 보정, 원본·출력 fps를 보여주는 재생 정보 HUD
- **시스템 연동:** MediaSession(잠금화면·블루투스 조작), 백그라운드 재생, PiP 자동 진입, 오디오 포커스, "연결 프로그램"·공유로 열기, TalkBack, Material You, 폴드 화면 대응
- **언어:** 영어, 한국어

자세한 기능 목록, 권한, 위협 분석은 [`APP_REPORT.md`](APP_REPORT.md)에 있습니다.

### 요구 사항

| 항목 | 버전 |
|---|---|
| Android | 8.0 (API 26) 이상, targetSdk 36 |
| 빌드 | Android Studio(내장 JBR 17) 또는 JDK 17, Android SDK 36 |
| Gradle | 래퍼 포함 (AGP 8.13, Kotlin 2.2) |

프레임 보간은 OpenGL ES 3.0 이상이 필요합니다. 지원하지 않는 기기에서는 보간 없이 일반 재생합니다.

### 빌드

```powershell
# Windows, Android Studio의 JBR을 쓰는 경우
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

.\gradlew.bat assembleDebug        # APK: app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat testDebugUnitTest    # 유닛 테스트
.\gradlew.bat lintDebug            # lint
```

macOS/Linux에서는 `./gradlew`를 씁니다. `local.properties`(SDK 경로)는 Android Studio가 처음 열 때 만들어 줍니다.

### 설치

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`-r`은 기존 데이터(설정, 이어보기)를 유지한 채 업데이트합니다. 릴리스 서명 설정은 저장소에 없습니다.

### 프로젝트 구조

```
app/src/main/java/com/grokplayer/
├─ data/        MediaStore 목록, 숨김 폴더 스캐너, 설정·이어보기 저장
├─ domain/      공용 모델
├─ player/      PlayerEngine(ExoPlayer, MediaSession), 백그라운드 서비스, 오디오 지연 보정
├─ interp/      프레임 보간(EGL/GLES 엔진, 셰이더, 모션 추정, 발열 제한)
└─ ui/          library, player, settings, theme, components
```

### 권한

| 권한 | 용도 |
|---|---|
| 영상 읽기 (`READ_MEDIA_VIDEO` 등) | 라이브러리 목록 |
| 모든 파일 접근 (`MANAGE_EXTERNAL_STORAGE`) | 숨김 폴더 보기를 켤 때만 요청 |
| 알림, foreground service | 백그라운드 재생 |
| 인터넷 | 사용자가 연 스트리밍 URL 재생 |

### 문서

- [`APP_REPORT.md`](APP_REPORT.md): 기능, 권한, 위협·위험 분석, 품질 현황
- [`FIX_REPORT.md`](FIX_REPORT.md): 작업 차수별 변경 내역과 테스트 시나리오
- [`FRAME_INTERPOLATION_REPORT.md`](FRAME_INTERPOLATION_REPORT.md): 보간 상태 확인(HUD) 설계
- [`TODO_MAIN_BRANCH.md`](TODO_MAIN_BRANCH.md): 기본 브랜치를 `main`으로 바꾸는 필수 작업

### 상태

버전 1.0.0. 빌드 성공, 유닛 테스트 30개 통과, lint 오류 0(경고 6개는 AGP 9 업그레이드가 필요한 의존성 버전). SM-F971N(Android 17)에서 실행 확인, 기능별 실기기 확인은 진행 중입니다.
