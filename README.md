# GrokPlayer

GPU 프레임 보간을 지원하는 Android 영상 플레이어입니다. 재생은 Media3(ExoPlayer)가 맡고, 저프레임 영상(예: 24fps)을 화면 주사율에 맞춰 블렌드 또는 모션 보간으로 부드럽게 보여줍니다. 서버, 계정, 광고·분석 SDK는 없습니다.

> **먼저 할 일:** 기본 브랜치가 아직 `initial-import`입니다. [`TODO_MAIN_BRANCH.md`](TODO_MAIN_BRANCH.md)를 따라 `main`으로 바꿔 주세요.

## 주요 기능

- **라이브러리:** 폴더 / 전체 영상 탭, 검색, 정렬, 그리드·목록 전환, 이어보기 진행 표시, 숨김 폴더(`.` 폴더·`.nomedia`) 보기 On/Off
- **플레이어:** 얇은 타임라인과 탐색 썸네일, 두 번 탭 누적 탐색, 밝기·볼륨·배속 제스처, 잠금·회전 고정, 오디오/자막 트랙, 자막 스타일, 배속·화면비, A-B 반복, 수면 타이머, 이퀄라이저
- **프레임 보간:** 끄기 / 블렌드 / 모션, 목표 fps 선택, 발열 시 자동 하향, 보간 지연만큼 오디오 동기 보정, 원본·출력 fps를 보여주는 재생 정보 HUD
- **시스템 연동:** MediaSession(잠금화면·블루투스 조작), 백그라운드 재생, PiP 자동 진입, 오디오 포커스, "연결 프로그램"·공유로 열기, TalkBack, Material You, 폴드 화면 대응
- **언어:** 영어, 한국어

자세한 기능 목록, 권한, 위협 분석은 [`APP_REPORT.md`](APP_REPORT.md)에 있습니다.

## 요구 사항

| 항목 | 버전 |
|---|---|
| Android | 8.0 (API 26) 이상, targetSdk 36 |
| 빌드 | Android Studio(내장 JBR 17) 또는 JDK 17, Android SDK 36 |
| Gradle | 래퍼 포함 (AGP 8.13, Kotlin 2.2) |

프레임 보간은 OpenGL ES 3.0 이상이 필요합니다. 지원하지 않는 기기에서는 보간 없이 일반 재생합니다.

## 빌드

```powershell
# Windows, Android Studio의 JBR을 쓰는 경우
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

.\gradlew.bat assembleDebug        # APK: app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat testDebugUnitTest    # 유닛 테스트
.\gradlew.bat lintDebug            # lint
```

macOS/Linux에서는 `./gradlew`를 씁니다. `local.properties`(SDK 경로)는 Android Studio가 처음 열 때 만들어 줍니다.

## 설치

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`-r`은 기존 데이터(설정, 이어보기)를 유지한 채 업데이트합니다. 릴리스 서명 설정은 저장소에 없습니다.

## 프로젝트 구조

```
app/src/main/java/com/grokplayer/
├─ data/        MediaStore 목록, 숨김 폴더 스캐너, 설정·이어보기 저장
├─ domain/      공용 모델
├─ player/      PlayerEngine(ExoPlayer, MediaSession), 백그라운드 서비스, 오디오 지연 보정
├─ interp/      프레임 보간(EGL/GLES 엔진, 셰이더, 모션 추정, 발열 제한)
└─ ui/          library, player, settings, theme, components
```

## 권한

| 권한 | 용도 |
|---|---|
| 영상 읽기 (`READ_MEDIA_VIDEO` 등) | 라이브러리 목록 |
| 모든 파일 접근 (`MANAGE_EXTERNAL_STORAGE`) | 숨김 폴더 보기를 켤 때만 요청 |
| 알림, foreground service | 백그라운드 재생 |
| 인터넷 | 사용자가 연 스트리밍 URL 재생 |

## 문서

- [`APP_REPORT.md`](APP_REPORT.md): 기능, 권한, 위협·위험 분석, 품질 현황
- [`FIX_REPORT.md`](FIX_REPORT.md): 작업 차수별 변경 내역과 테스트 시나리오
- [`FRAME_INTERPOLATION_REPORT.md`](FRAME_INTERPOLATION_REPORT.md): 보간 상태 확인(HUD) 설계
- [`TODO_MAIN_BRANCH.md`](TODO_MAIN_BRANCH.md): 기본 브랜치를 `main`으로 바꾸는 필수 작업

## 상태

버전 1.0.0. 빌드 성공, 유닛 테스트 30개 통과, lint 오류 0(경고 6개는 AGP 9 업그레이드가 필요한 의존성 버전). SM-F971N(Android 17)에서 실행 확인, 기능별 실기기 확인은 진행 중입니다.
