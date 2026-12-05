# GrokPlayer 개선 적용 상세 보고서

## 목적과 기준
- 기준 브랜치: `initial-import`, 커밋 `dde425a56fdcd110474e0f768185a46981515595`
- 2026-10-01 개선 보고서의 재생 정확성 → 자원/기록 안전성 → 제목 보호/접근성 → 진단 UI 순서로 반영했습니다.
- 기존 Media3 재생, 보간 알고리즘, 발열 하향, 오디오 보정, 자막/EQ/제스처/라이브러리 기능을 삭제하거나 새로운 권한을 요구하지 않습니다. 검토용 변경 브랜치이며 병합·배포하지 않습니다.

## 파일별 이유·목적·방법

### 최신 재생 요청 보장
`player/PlaybackGuards.kt`, `player/PlayerEngine.kt`
- 이전: A/B의 이어보기 조회가 역순으로 완료되면 늦은 A가 B를 덮을 수 있었습니다.
- 이후: 요청마다 증가하는 generation과 준비 Job을 사용합니다. 이전 Job을 취소하고 suspend 후 현재 요청인지 확인한 다음에만 재생 및 loadedUris/index를 확정합니다. release도 세대를 바꿉니다.
- 현재 A 재생 중 B를 준비하다 A를 다시 선택하는 경우에도 B를 먼저 무효화한 뒤 중복 재생 여부를 판단합니다. 현재 요청의 준비 실패만 error 상태에 연결합니다.

### 활성 엔진 소유권
`player/PlaybackGuards.kt`, `player/ActivePlayback.kt`, `PlayerEngine.kt`, `ui/player/PlayerScreen.kt`
- 엔진별 identity token으로 claim/owns/release를 통합했습니다. A 생성→B 생성→A release에서 A는 B의 session/controls/title/playing/service/PiP player를 지우지 못합니다.
- 이전 엔진의 재생 상태 이벤트, player 재생성, identity 게시, 화면 lifecycle의 백그라운드 전환도 소유권을 검사합니다. 각 엔진의 자기 Exo/MediaSession/host 자원 해제는 계속 수행합니다.

### UI 스레드를 막지 않는 GL 종료
`interp/DefaultInterpolationHost.kt`
- 기존 GL thread의 release→quit 순서를 유지하되 `join(3000)` 대기는 daemon reaper로 옮겼습니다. UI에서 뒤로가기/디코더 변경을 3초간 block하지 않습니다.
- 먼저 decoder output을 분리하고 engineToken으로 낡은 콜백을 무효화합니다. GL retirement가 끝나기 전에는 같은 host의 새 GL을 만들지 않습니다. release가 끝났을 때 main으로 돌아와 필요한 경우 재생성합니다.
- 3초 후에도 thread가 살아 있으면 경고를 기록합니다. GPU 드라이버가 실제로 멈춘 경우 강제 EGL 해제/사용자 미디어 재생 성공을 보장하지 않습니다. 이 부분은 실기기 지연 주입·surface 수명 계측이 필수입니다.

### 손상된 이어보기 원본 보존
`data/BookmarkSafety.kt`, `data/MediaStoreVideoRepository.kt`, `PlayerEngine.kt`, `PlayerScreen.kt`
- 정상 빈 값과 parse 실패를 구분하고 URI/필수 필드/정수·비음수 시간을 검사합니다.
- 손상 원문은 DataStore `map_corrupt_backup`에 정확히 보존한 뒤 새 기록을 저장합니다. 이미 다른 손상 원문이 보관되어 있으면 덮어쓰지 않고 새 저장을 중단합니다. DataStore edit transaction 안에서 검사/보존/저장을 수행합니다.
- 손상 원문을 복구용으로 보존했고 앱 데이터를 지우지 말라는 비차단 안내를 재생 조작부에 표시합니다. 기존 VideoRepository 계약은 변경하지 않았습니다.
- 구버전 map의 형식을 유지했습니다. 자동 복구/백업 내보내기 UI, 새 스키마 버전 마이그레이션, 오래된 항목 자동 삭제는 사용자 기록 손실 위험 때문에 이번 변경에서 설계 보류합니다.

### 제목 보호 옵션
`domain/Models.kt`, `data/UserPreferences.kt`, `ui/settings/SettingsScreen.kt`, `PlayerEngine.kt`, `PlaybackService.kt`, 양 언어 `strings_settings.xml`
- 기본 ‘미디어 제목 보호’를 추가합니다. 앱 안에서는 실제 제목을 유지하고 시스템 MediaItem metadata/notification에는 일반 앱 제목을 사용합니다. 설정을 바꾸면 현재 queue의 metadata도 갱신합니다.
- 잠금화면용 publicVersion과 private/public visibility를 함께 설정합니다. 재생 제어는 유지합니다.
- 개인정보 전체 익명화 기능은 아닙니다. URI/앱 내부 목록·외부 시스템 컨트롤러 동작은 각각 확인해야 합니다. Bluetooth/Android 미디어 카드/알림 차단/PiP의 실제 노출은 기기 검증 전 완료로 주장하지 않습니다.

### 접근성 자동 숨김·모션
`PlayerScreen.kt`, `UserPreferences.kt`, `Models.kt`, `SettingsScreen.kt`, 양 언어 문자열
- Compose AccessibilityManager의 권장 timeout을 반영합니다. touch exploration, keyboard input mode, top/dock focus, scrubbing 중에는 자동 숨김을 보류합니다.
- ‘재생 조작부 고정’ 옵션을 영속화하고 기존 영상 탭의 명시적 숨김은 유지합니다.
- ‘재생 화면 모션 줄이기’는 조작부·패널 tween을 0으로 바꾸며 프레임 보간 옵션은 변경하지 않습니다. OS animation scale 처리는 Compose의 기존 동작을 유지합니다. PiP/잠금 상태에는 추가 요약·경고를 표시하지 않습니다.

### 썸네일 실패 회복과 메모리
`ui/player/SeekThumbnails.kt`
- URI 실패가 세션 내내 고정되던 것을 5초 cooldown 후 재시도로 바꿨습니다. 다른 URI를 성공적으로 열면 실패 상태를 지웁니다.
- 캐시 키에 URI·위치·요청 크기를 넣고 8 MiB byte 한도와 32개 항목 한도를 함께 적용했습니다. 요청 크기는 1~1024px로 제한합니다.
- close 후 새로운 decode를 차단하고 retriever/cache 정리는 기존 serial IO lane에서 실행합니다. 화면에 표시 중일 수 있는 Bitmap을 강제 recycle하지 않습니다.
- 보안/영구 포맷/일시 provider 오류를 완전히 분류하지는 않습니다. 5초 cooldown은 제한된 재시도 정책이며 실제 URI 권한 복구 알림 연동은 후속 게이트입니다.

### 보간 설정과 실제 상태 한 줄
`PlayerScreen.kt`, 양 언어 `strings_player.xml`
- 조작부 근처에 설정 모드·실제 적용 모드·fallback 이유를 지속 텍스트로 보여줍니다. 자세한 fps/프레임 카운터는 기존 HUD에 유지합니다.
- 경고/진단은 실제 엔진 stats에서 읽습니다. HTML 시안이나 장식 애니메이션을 실제 생성 프레임 수로 표시하지 않습니다.

## 실행 검증과 한계
- 공식 Maven Central의 Kotlin 2.2.10 compiler 및 JUnit 4.13.2로 **실제 production guard/safety 함수**를 컴파일하여 `PlaybackGuardsTest` 6개, `BookmarkSafetyTest` 9개, 총 15개 통과했습니다.
- 요청 역순 완료/해제 후 무효화, 이전 owner 해제, equals가 같지만 identity가 다른 token, 손상 원문 보존/다른 원문 덮어쓰기 거절, 정상/음수/문자열/소수 필드를 검사했습니다.
- 전체 Kotlin source/test tree-sitter 구문 검사: 오류 0. 전체 resource XML parse: 통과. `git diff --check`: 통과.
- `GRADLE_USER_HOME=/tmp/grok-gradle bash gradlew testDebugUnitTest --no-daemon`는 Gradle distribution 다운로드 단계에서 `java.net.SocketException: Network is unreachable`로 중단됐습니다. 이 단계는 테스트 실패가 아니라 빌드 준비 실패입니다. Android SDK/실기기 환경도 확보되지 않았습니다.
- 위 내용은 로컬 검증의 한계입니다. 이후 GitHub Actions에서 전체 Kotlin/Android 컴파일, unit test, lint, debug APK 빌드가 통과했습니다(아래 실제 실행 결과 참조). **설치/GPU/디코더·A/V/접근성/프라이버시 실기기 QA는 실행하지 않았습니다**. 빌드 성공이 실기기 동작을 대신하지 않습니다.

## 원 보고서 항목별 상태/후속 게이트
| 항목 | 이번 구현 | 남은 작업의 성격 |
|---|---|---|
| 최신 재생 generation | 구현·guard 단위 테스트 통과 | 실제 repository 지연/연속 Intent 통합 시험: runtime gate |
| ActivePlayback owner | 등록/해제/갱신/화면 lifecycle 적용 | 겹친 화면/회전/service/PiP 통합 시험: runtime gate |
| GL UI blocking | 순서 보존 비동기 대기·재생성 gate | 오래 걸리는 driver 종료/누적 thread/EGL 계측: GPU runtime blocker |
| 손상 bookmark | 원문 격리·필드 검증·안내 | 복구 UI/버전/보존 정책: 명시적 설계 보류; 1만 건·동시 edit: native test gate |
| 잠금화면 제목 | 기본 보호·metadata·notification·설정 구현 | Bluetooth/미디어 카드/기기별 노출: privacy runtime gate |
| 자동 숨김 접근성 | 권장 timeout·탐색/키보드/focus 보류·고정 옵션 | TalkBack/Switch Access/대형 글꼴: runtime gate |
| 썸네일 retry/cache | cooldown·크기 키·byte/entry 예산·close guard | 오류 원인별 정책/권한 회복 이벤트: 후속 기능; 회전/긴 drag: runtime gate |
| 설정/실제 보간 summary | 한 줄 상태·기존 상세 HUD 유지 | 열 하향·배속·HDR 실제 상태: runtime gate |
| UI motion와 보간 분리 | 재생 화면 모션 토글·기존 보간 유지 | 앱 전체 모든 화면 모션 정책 통합: 별도 UI 범위 |
| 기존 기능 회귀 | 전체 45개 단위 테스트·lint·debug APK 빌드 통과 | 60·120Hz·HDR·fold/설치 후 동작: 실제 기기 gate |

## 검토 순서
1. `testDebugUnitTest`, `lintDebug`, `assembleDebug`의 CI 통과 결과와 아래 APK SHA를 확인합니다.
2. A 지연/B 성공/A release fixture와 GL release 지연을 계측합니다.
3. 잠금화면/미디어 카드의 제목 옵션 및 TalkBack 조작 3초 이상을 확인합니다.
4. 24/30/60fps, 회전/PiP/자막/배속/장시간 발열/오디오 동기를 기존 기능과 비교합니다.

## 후속 재검토: 실제 주기/일시정지 저장의 복구 안내
독립 검토에서 최초 주기 저장의 예외를 기존 `runCatching`이 삼켜 복구 안내가 나오지 않는 경로를 발견했습니다. 주기·일시정지·release 모두 `writeBookmark` → `persistBookmarkWithRecovery` 하나로 통일했습니다. 실제 공유 writer의 notice→warning/성공/cancellation 전파 3개 Kotlin 테스트와, periodic 경로가 공유 writer를 호출하고 직접 저장을 우회하지 않는 소스 연결 회귀 1개를 추가했습니다. Android 화면 출력 자체는 여전히 실기기 검증 대상입니다.

### 지연 재생과 owner/일시정지의 통합
준비 완료 시 per-engine 세대뿐 아니라 현재 ActivePlayback owner인지 확인하도록 강화했습니다. pause/stop/백그라운드 pause는 준비 세대를 무효화하고 Job을 취소합니다. pause 뒤 명시적으로 재생을 누르면 보관된 준비 요청을 새 세대로 다시 시작할 수 있으며 stop/release는 준비 요청을 버립니다. old owner의 늦은 완료 및 cancellation을 무시하는 resume read도 guard에서 차단하는 2개 Kotlin 테스트와 실제 prepare/pause/stop 코드 연결 회귀를 추가했습니다.

## Android 빌드·테스트 검증 게이트
전체 Git tree에서 기존 `.github/workflows`가 없음을 확인한 뒤 `.github/workflows/android-review.yml`을 추가했습니다. 기본 브랜치 `initial-import` 대상 PR 트리거를 유지하며, APK 빌드와 테스트 요청에 따라 작업 브랜치 `improve/playback-safety-20261001`의 push만 추가했습니다. `contents: read` 권한으로 JDK 17/명시 SDK에서 `testDebugUnitTest lintDebug assembleDebug --continue`를 실행합니다. checkout 인증정보를 저장하지 않습니다.

2026-10-01 실제 로컬 명령 `GRADLE_USER_HOME=/tmp/grok-gradle bash gradlew testDebugUnitTest lintDebug assembleDebug --no-daemon --stacktrace`를 다시 실행했지만 Gradle 9.4.1 배포 다운로드에서 `java.net.SocketException: Network is unreachable`로 끝났습니다. 이에 GitHub Actions의 빌드 결과를 별도로 확인합니다. 이 문서 갱신 시점에는 해당 실행이 아직 시작되지 않았으며 성공을 주장하지 않습니다.

진단 목적의 debug APK, 단위 테스트 XML/HTML, lint 보고서, Gradle 로그를 commit SHA가 포함된 Actions artifact로 7일 보관합니다. APK가 생성되면 SHA-256과 `apksigner verify --verbose --print-certs` 출력도 남깁니다. 기본 Android debug 서명만 사용하고 release 서명/배포/비밀 키/기기 설치/자동 병합은 추가하지 않습니다. SDK나 외부 의존성 상태에 문제가 있으면 이를 실제 실패로 기록합니다. 실행 링크와 정확한 SHA는 최종 검증 결과에 함께 제공합니다.

첫 Actions 실행 [36816872941](https://github.com/paul93626/GrokPlayer/actions/runs/36816872941)은 `418fa49c736fa42da29ddd69b2815a84ee8f886f`에서 SDK 준비 단계의 `sdkmanager: command not found`로 끝났습니다. 실제 사용된 ubuntu-24.04 이미지의 공식 설치 목록에 SDK 36.1/build-tools 36.0.0이 이미 있으므로 설치 명령을 제거하고 해당 파일의 존재를 검증하도록 수정했습니다. 새 SDK 라이선스를 수락하거나 SDK 버전을 낮추지 않습니다. 첫 실행에서는 Gradle/테스트/lint/APK 단계가 실행되지 않았고 APK도 생성되지 않았습니다.


## 실제 APK·전체 단위 테스트·lint 결과 (2026-10-01)

- 빌드 브랜치: `improve/playback-safety-20261001`
- 검증된 코드/워크플로 커밋: [`cec86555f1b904d55404921e67ba51bcbcc0b95f`](https://github.com/paul93626/GrokPlayer/commit/cec86555f1b904d55404921e67ba51bcbcc0b95f)
- 실제 실행: [Android review checks #2 / 36816992427](https://github.com/paul93626/GrokPlayer/actions/runs/36816992427)
- 실행 명령: `bash gradlew testDebugUnitTest lintDebug assembleDebug --continue --no-daemon --stacktrace`
- 결과: **BUILD SUCCESSFUL**, 7분 16초, 53개 task 실행. 실제 runner의 사전 설치 SDK 확인부터 artifact 업로드까지 성공했습니다.
- 단위 테스트: JUnit XML 8개 suite의 **45개 전부 통과**, failures/errors/skipped 각 0. 이번 guard/bookmark 15개와 기존 테스트 30개를 함께 실행했습니다.
- lint: **오류 0, 경고 7**. `OldTargetApi` 1개와 의존성 새 버전 권고 `GradleDependency` 6개입니다. 경고를 숨기거나 lint 기준을 완화하지 않았고 이 검증을 위해 의존성을 변경하지 않았습니다.
- APK 공개 서명 검증: `apksigner verify --verbose --print-certs` 성공, APK Signature Scheme v2, signer 1개, `C=US, O=Android, CN=Android Debug`.

### 빌드된 파일과 식별 정보

[APK·unit/lint 보고서·로그 ZIP 다운로드](https://github.com/paul93626/GrokPlayer/actions/runs/36816992427/artifacts/11142430640). 이 Actions artifact는 2026-10-08 04:58:06 UTC에 만료 예정입니다.

| 항목 | 실제 산출물 값 |
|---|---|
| variant / 파일 | debug / `app/build/outputs/apk/debug/app-debug.apk` |
| package | `com.grokplayer` |
| versionName / versionCode | `1.0.0` / `1` |
| min SDK / target SDK | `26` / `36` |
| ABI | arm64-v8a, armeabi-v7a, x86, x86_64 |
| APK 크기 | 24,453,122 bytes |
| APK SHA-256 | `d76634e444ad08e177b9a4c7dbe31179ad76aeba7b202a7f6755394e304c6056` |
| debug 공개 인증서 SHA-256 | `eef0e1606c192b2625ddc4d91ba7789a9de663e40f7e4d6383a7a9214f435735` |
| artifact ZIP 크기 | 23,499,074 bytes |
| artifact ZIP SHA-256 | `8c36ea510f355d59573aec954837c43c8b58f72b070de1a2b966a9712b696092` |

artifact를 내려받아 ZIP SHA-256과 APK 자체 SHA-256을 다시 계산했고, CI에서 기록한 값과 모두 일치했습니다. 위 버전/SDK/ABI는 소스 추정이 아니라 `aapt dump badging`으로 실제 APK manifest에서 읽었습니다. 이 보고서 결과 추가는 문서만 변경하며, 위 APK가 생성된 정확한 커밋은 `cec86555f1b904d55404921e67ba51bcbcc0b95f`입니다.

### 남은 검증 범위

이 APK는 CI runner가 생성한 기본 debug 인증서로 서명되었습니다. 기존에 설치한 앱과 서명 키가 같다고 확인하지 않았으므로 덮어쓰기 설치를 보장하지 않습니다. 사용자 기기 연결/ADB/설치는 수행하지 않았습니다. release 서명·키 보관·배포 설정도 변경하지 않았습니다. GPU/codec/회전/PiP/잠금화면·Bluetooth 제목/TalkBack/장시간 재생과 사용자 기록 복구는 위 상태표의 실기기·설계 후속 항목으로 남습니다.
