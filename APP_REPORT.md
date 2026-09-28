# GrokPlayer 앱 보고서

작성일: 2026-09-28 · 버전 1.0.0 (versionCode 1) · 패키지 `com.grokplayer`

GrokPlayer는 Kotlin/Jetpack Compose로 만든 Android 로컬·스트리밍 영상 플레이어다. 재생은 Media3(ExoPlayer)가 맡고, GPU 기반 프레임 보간(블렌드/모션)으로 저프레임 영상을 부드럽게 보여주는 것이 특징이다. 서버, 계정, 분석·광고 SDK는 없다.

## 1. 기술 구성

| 항목 | 내용 |
|---|---|
| 언어/UI | Kotlin, Jetpack Compose, Material 3 |
| 재생 | Media3 1.11.1 (ExoPlayer, HLS, DASH, Session) |
| 썸네일 | Coil 2.7 (video frame), `MediaMetadataRetriever` |
| 저장 | DataStore Preferences (설정 `user_prefs`, 이어보기 `playback_bookmarks`) |
| SDK | minSdk 26 (Android 8.0), targetSdk 36, compileSdk 36.1 |
| 빌드 | AGP 8.13, JDK 17 |
| 규모 | Kotlin 소스 46개, 약 1.1만 줄. 유닛 테스트 30개 |

### 소스 구조 (`app/src/main/java/com/grokplayer`)

| 패키지 | 역할 |
|---|---|
| `data/` | MediaStore 영상 목록, 숨김 폴더 스캐너, 설정·이어보기 저장소 |
| `domain/` | 공용 모델(`VideoItem`, `UserPrefs` 등) |
| `player/` | `PlayerEngine`(ExoPlayer·MediaSession), 백그라운드 재생 서비스, 오디오 지연 보정, 화면비 계산 |
| `interp/` | 프레임 보간: EGL/GLES 엔진, 셰이더, CPU 모션 추정, 발열 제한 |
| `ui/library` | 라이브러리(폴더/전체 영상 탭, 검색, 정렬, 권한 안내) |
| `ui/player` | 플레이어 화면, 컨트롤, 제스처 오버레이, 패널, 탐색 썸네일 |
| `ui/settings` | 설정 화면 |
| `ui/theme` | 테마, 디자인 토큰, Material You |

## 2. 기능

### 라이브러리
- 폴더 / 전체 영상 탭. 폴더를 누르면 폴더 안으로 들어감. 폴더 경로(트리) 보기 옵션.
- 그리드/목록 전환, 검색, 정렬(날짜·이름·길이·크기, 오름/내림).
- 영상 카드: 썸네일, 이어보기 진행 막대, 해상도·용량, NEW 표시. 파일명은 확장자를 빼고 표시.
- 파일 열기(SAF), 네트워크 주소 열기(http/https).
- 숨김 폴더 보기 On/Off: `.`으로 시작하는 폴더, `.nomedia` 폴더, `.` 파일까지 표시(모든 파일 접근 권한 필요).
- 폴드 펼친 화면에서 2~5열 그리드, 설정 화면 폭 제한.

### 외부 앱 연동
- "연결 프로그램" 선택 창에 표시: `video/*`, MKV·MP4·OGG 애플리케이션 타입, HLS·DASH, 로컬 `application/octet-stream`, MIME 없는 확장자 URL(Android 12+).
- 공유 → GrokPlayer(`ACTION_SEND video/*`).

### 플레이어
- 타임라인(얇은 막대, 드래그 시 손잡이 확대, 남은 시간 전환), 탐색 썸네일(키프레임 → 정확한 프레임 2단계).
- 제스처: 탭(컨트롤 표시), 두 번 탭(좌·우 탐색 누적 +10→+20→+30, 가운데 재생/일시정지), 좌우 밀기(탐색), 위아래 밀기(밝기·볼륨), 길게 누르기(배속).
- 하단 칩: 보간 모드, 배속(0.05 단위 슬라이더·프리셋), 화면비(맞춤·채우기·늘이기·16:9·4:3), 자막.
- 잠금 모드, 회전 고정 버튼, 반복·A-B 구간 반복·수면 타이머·이퀄라이저·PiP(더보기 패널).
- 오디오/자막 트랙 선택(읽기 쉬운 이름), 디코더 전환(자동/하드웨어/소프트웨어) 시 트랙 유지.
- 오류 화면: 제목, 라이브러리로, 다시 시도, 소프트웨어 디코더로 재시도.
- 제스처 안내(첫 재생 1회, 더보기에서 다시 보기).
- 재생 정보 HUD: 원본 fps, 출력 fps(실제로 새로 보인 프레임), GL 갱신/초, 입력·중간·누락 프레임 수, 대체 사유.

### 프레임 보간
- 모드: 끄기 / 블렌드(두 프레임 혼합) / 모션(모션 벡터 기반 워프).
- 목표 fps(화면 주사율 또는 48/60/90/120).
- 0.9~1.1배속에서만 동작, 재생 속도를 반영한 위상 계산.
- 발열 상태에 따라 모션 → 블렌드 → 끄기로 자동 하향.
- 보간 지연만큼 오디오를 늦춰 음성-영상 동기 유지.

### 시스템 연동
- MediaSession + MediaStyle 알림: 잠금화면·알림·블루투스/헤드셋 버튼 조작.
- 오디오 포커스(통화·다른 앱 재생 시 일시정지).
- 백그라운드 재생(foreground service, `mediaPlayback` 타입), 알림 권한은 재생 화면에서 미리 요청.
- PiP: Android 12+ 자동 진입, 영상 위치에서 전환 애니메이션.
- 자막 스타일(크기, 위치, 배경), Material You 색상(선택), 밝기 기억, 방향 고정.
- TalkBack: 제스처 대체 동작, 시크바 위치 안내, 선택 상태 안내.
- 영어/한국어 전체 번역.

## 3. 권한

| 권한 | 용도 | 요청 시점 |
|---|---|---|
| `READ_MEDIA_VIDEO` / `READ_MEDIA_VISUAL_USER_SELECTED` (13+), `READ_EXTERNAL_STORAGE` (≤12) | 영상 목록 | 라이브러리 첫 진입 |
| `MANAGE_EXTERNAL_STORAGE` | 숨김 폴더 스캔 | "숨김 폴더 보기"를 켤 때만, 시스템 설정 화면에서 사용자가 허용 |
| `POST_NOTIFICATIONS` | 백그라운드 재생 알림 | 백그라운드 재생 사용 시 |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK` | 백그라운드 재생 | 설치 시 |
| `INTERNET`, `ACCESS_NETWORK_STATE` | 스트리밍 URL 재생 | 설치 시 |
| `MODIFY_AUDIO_SETTINGS` | 볼륨 제스처 | 설치 시 |

외부 노출 컴포넌트는 `MainActivity`(런처·VIEW·SEND) 하나다. `PlaybackService`, `PlayerActionReceiver`는 `exported=false`, 모든 PendingIntent는 `FLAG_IMMUTABLE`.

## 4. 위협 및 위험 사항

심각도: 높음 / 중간 / 낮음. "상태"는 현재 코드 기준이다.

### 4-1. 보안·개인정보

| # | 위협 | 심각도 | 설명 | 상태 / 권장 대응 |
|---|---|---|---|---|
| S1 | 평문 HTTP 허용 | 중간 | `usesCleartextTraffic="true"`. 사용자가 연 http 스트림은 암호화되지 않아, 같은 네트워크에서 내용 열람·변조가 가능하다. | 의도된 기능(백엔드 없음, 사용자가 연 URL만). 필요하면 `networkSecurityConfig`로 로컬 네트워크(NAS 등)만 허용하고 나머지는 HTTPS 강제. |
| S2 | 모든 파일 접근 권한 | 중간 | `MANAGE_EXTERNAL_STORAGE`를 허용하면 앱이 저장소 전체를 읽을 수 있다. 앱에 취약점이 생기면 피해 범위가 커진다. Play 스토어는 이 권한에 별도 심사를 요구한다. | 옵션을 켤 때만 요청, 영상 확장자만 수집. 스토어 배포 시 심사 사유 준비 또는 SAF 폴더 선택 방식으로 대체 검토. 필요 없으면 시스템 설정에서 권한 회수 가능. |
| S3 | 악성·손상 미디어 파일 | 중간 | 영상 파싱은 Media3 추출기와 기기 코덱이 한다. 조작된 파일은 역사적으로 코덱 취약점의 주요 경로였다. 외부 앱이 VIEW/SEND로 임의 파일을 넘길 수 있다. | 앱 코드는 파싱하지 않음. Media3·Coil을 최신으로 유지하고, 기기 보안 업데이트 적용. |
| S4 | 외부 인텐트로 전달되는 URI | 낮음 | `MainActivity`가 exported라 다른 앱이 `file://`, `content://`, http URI를 보내 재생시킬 수 있다. 모든 파일 접근 권한이 켜져 있으면 다른 앱이 직접 읽지 못하는 경로도 GrokPlayer가 열 수 있다(confused deputy). 다만 앱은 재생만 하고 내용을 밖으로 보내지 않는다. | 현재 위험 낮음. `file://` 수신을 앱 내부 전용 경로로 제한하거나, 외부 인텐트 재생 전 확인 단계를 두는 방안 검토. |
| S5 | 시청 기록 백업 | 낮음 | `allowBackup="true"`에 백업 규칙이 없어, 설정과 이어보기 기록(영상 URI·위치)이 Google 백업·기기 이전에 포함된다. | 원치 않으면 `dataExtractionRules`로 `playback_bookmarks` 제외. |
| S6 | 로그 | 낮음 | 로그는 보간/GL 오류와 발열 상태만 남기고, 파일 경로나 URL은 남기지 않는다. | 문제 없음. |
| S7 | 난독화·서명 | 낮음 | 릴리스 빌드 `isMinifyEnabled=false`, 서명 설정이 저장소에 없다(키 유출 위험은 없음). | 배포 시 R8 활성화와 서명 키는 저장소 밖(환경변수·키스토어)에서 관리. |

### 4-2. 안정성·성능

| # | 위험 | 심각도 | 설명 | 상태 / 권장 대응 |
|---|---|---|---|---|
| R1 | GPU·발열·배터리 | 중간 | 모션 보간은 매 프레임 모션 추정과 워프를 한다. 4K에서 부하가 크다. | 발열 단계별 자동 하향 구현. 실기기에서 장시간 재생 발열 측정 필요. |
| R2 | 숨김 폴더 스캔 시간 | 중간 | 켜면 새로고침마다 저장소 전체를 탐색하고 숨김 영상마다 메타데이터를 읽는다. 파일이 많으면 수 초 걸릴 수 있다. | 깊이 제한, 동시 4개, 메모리 캐시. 느리면 결과 디스크 캐시·변경 감지 도입. |
| R3 | 탐색 썸네일 디코딩 | 낮음 | `MediaMetadataRetriever`는 중간 취소가 안 되고, 키프레임 간격이 긴 파일은 정확한 프레임이 늦다. | 키프레임 선표시로 완화. |
| R4 | 백그라운드 서비스 제약 | 낮음 | Android 12+는 백그라운드에서 foreground service 시작을 막을 수 있다. | 거부 시 크래시 대신 일시정지 처리. |
| R5 | 비표준 인텐트 | 낮음 | `application/octet-stream`으로 들어온 파일이 영상이 아니면 재생 오류 화면이 뜬다. content URI의 HLS는 확장자를 알 수 없으면 형식 추정이 실패할 수 있다. | 오류 화면으로 안전하게 처리됨. 필요하면 인텐트 MIME을 MediaItem에 전달. |
| R6 | RTSP 주소 | 낮음 | 주소 입력창은 `rtsp://`를 받아들이지만 `media3-exoplayer-rtsp` 모듈이 없어 재생되지 않는다. | 모듈 추가 또는 입력 허용 목록에서 rtsp 제거. |

### 4-3. 유지보수

| # | 항목 | 설명 |
|---|---|---|
| M1 | 의존성 | androidx core/lifecycle/navigation 최신판은 AGP 9.1 + compileSdk 37이 필요해 한 단계 낮은 버전을 사용 중(lint 경고 6개). 빌드 도구 업그레이드가 별도 작업으로 남아 있다. |
| M2 | 큰 파일 | `PlayerScreen.kt`(1,133줄), `GlInterpEngine.kt`(1,027줄), `PlayerEngine.kt`(903줄). 기능 추가 시 분리 고려. |
| M3 | 계측 테스트 없음 | 유닛 테스트 30개(보간 알고리즘, 화면비, 파일명, 라벨, 숨김 스캐너)만 있고 UI·재생 계측 테스트는 없다. 실기기 수동 확인에 의존한다. |

## 5. 품질 현황 (2026-09-28)

| 검사 | 결과 |
|---|---|
| `assembleDebug` | 성공 |
| `testDebugUnitTest` | 30개 통과 |
| `lintDebug` | 오류 0, 경고 6 (모두 M1 의존성 버전) |
| 독립 코드 리뷰 | 1회 수행, 결함 2·위험 2 발견 후 수정 |
| 실기기 | SM-F971N(Android 17)에 설치, 실행·크래시 없음 확인. 기능별 수동 확인은 진행 중 |

## 6. 실기기 확인이 남은 항목

- 백그라운드 재생, 잠금화면·블루투스 조작, 통화 시 일시정지
- 앱 전환 반복 시 안정성, 디코더 전환 후 트랙 유지
- 폴드 커버/메인 화면 전환, PiP 자동 진입, 방향 고정
- 발열 제한 동작(`adb shell cmd thermalservice override-status 2/3`)
- 숨김 폴더: 권한 허용 후 자동 켜짐, `.nomedia` 폴더 표시, 끄면 사라짐
- "연결 프로그램"·공유로 열기

## 7. 관련 문서

- `FIX_REPORT.md`: 작업 차수별 변경 내역과 테스트 시나리오
- `FRAME_INTERPOLATION_REPORT.md`: 프레임 보간 상태 확인(HUD) 설계
