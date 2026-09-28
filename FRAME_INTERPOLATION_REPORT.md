# 프레임 보간 상태 확인 개선 보고서

## 작업 결과

프레임이 실제로 보간됐는지 HUD에서 확인할 수 있도록 타임스탬프 연결, 프레임 집계, 표시 항목을 수정했습니다. 보간 ON/OFF A/B 비교 기능은 이번 범위에 넣지 않았습니다.

## 변경한 부분

### 1. 텍스처 프레임과 PTS를 정확히 연결

이전에는 Media3 메타데이터 PTS를 FIFO로 꺼내 다음 래치 프레임에 붙였습니다. 프레임 알림이 합쳐지거나 버퍼를 건너뛰면 픽셀과 PTS가 달라질 수 있었습니다.

이제 메타데이터에서 Surface 출력 타임스탬프와 미디어 PTS의 매핑을 저장하고, `SurfaceTexture.timestamp`와 정확히 일치하는 항목만 사용합니다. 유효한 Media3 `releaseTimeNs`를 키로 쓰고, 사용할 수 없을 때는 PTS를 나노초로 바꾼 값을 씁니다. Media3는 `releaseTimeNs`를 프레임 표시 예정 시스템 시각으로 정의하며, Android는 `SurfaceTexture` timestamp의 원점이 생산자에 따라 다르다고 명시합니다. 매핑 큐는 32개로 제한합니다. 일치하는 PTS가 없는 이미지는 화면 표시에는 사용하되, 보간 쌍에는 넣지 않고 누락으로 기록합니다. 시크와 재생 위치 불연속에서는 매핑과 프레임 쌍을 초기화합니다. [Media3 VideoFrameMetadataListener 문서](https://developer.android.com/reference/androidx/media3/exoplayer/video/VideoFrameMetadataListener), [SurfaceTexture.getTimestamp 문서](https://developer.android.com/reference/android/graphics/SurfaceTexture#getTimestamp())

### 2. 실제 보간 결과만 집계

HUD에 다음 누적 카운터를 추가했습니다.

- **입력:** Media3 프레임 메타데이터 콜백 수
- **중간:** 혼합 비율이 `0 < t < 1`이고 EGL 화면 스왑이 성공한 결과 수. 같은 프레임 쌍과 혼합 비율의 반복 렌더는 한 번만 셉니다.
- **누락:** 보간이 활성화된 동안 타임스탬프가 매칭되지 않거나, 프레임 PTS 간격이 유효 범위를 벗어난 경우

정상적인 첫 프레임 대기는 누락으로 세지 않습니다. 세 카운터는 시크·불연속과 보간 모드 변경 때 함께 초기화되어 같은 관찰 구간을 나타냅니다.

### 3. 표시 경로와 FPS의 의미를 분리

요청 모드와 적용 모드에 더해 실제 출력 경로(OFF / BLEND / MOTION)를 표시합니다. MOTION을 선택해도 모션 벡터가 준비되지 않은 프레임은 BLEND 경로로 표시됩니다.

HUD의 **GL 렌더링 fps** 항목은 중간 프레임 수가 아니라 성공한 EGL 화면 스왑 속도입니다. 보간 OFF 상태에서도 GL이 원본 프레임을 렌더하면 이 속도를 표시하고, 직접 출력 fallback에서는 측정할 수 없어 `—`로 표시합니다. 중간 프레임 여부는 별도 카운터로 판단할 수 있습니다. 보간이 켜진 직후 원본 FPS로 대체 표시하거나 오래된 출력 FPS를 유지하지 않도록 했습니다.

## 수정한 파일

- `app/src/main/java/com/grokplayer/interp/InterpSession.kt` — 타임스탬프 매핑과 집계 카운터
- `app/src/main/java/com/grokplayer/interp/InterpolationHost.kt` — 통계 모델 필드
- `app/src/main/java/com/grokplayer/interp/DefaultInterpolationHost.kt` — Media3 메타데이터 연결, 모드 및 구간 초기화, 통계 전달
- `app/src/main/java/com/grokplayer/interp/gl/GlInterpEngine.kt` — 정확한 프레임 매칭, 유효 프레임 쌍 판정, 스왑 후 집계와 렌더 FPS
- `app/src/main/java/com/grokplayer/ui/player/PlayerScreen.kt` — HUD 통계 표시
- `app/src/main/res/values/strings_player.xml` — 영어 HUD 문구
- `app/src/main/res/values-ko/strings_player.xml` — 한국어 HUD 문구

## 검증 및 남은 한계

- 코드 경로와 HUD 참조를 검토했고, 별도 코드 리뷰에서 추가 수정 후 PASS를 받았습니다.
- `:app:testDebugUnitTest`와 `:app:assembleDebug`를 실행했고, Gradle의 기존 문제 보고서 파일 충돌을 피하도록 `--no-problems-report`를 지정해 전체 빌드를 성공적으로 마쳤습니다. 단위 테스트 XML 결과는 17개 통과, 실패·오류 0개입니다(보간 알고리즘 11개, 화면 비율 레이아웃 6개).
- 생성된 최신 Debug APK를 Samsung SM-F971N에 설치하고 실행했습니다. 앱 시작 상태는 정상(`Status: ok`)이었고, `AndroidRuntime` 및 `GrokInterp` 오류 로그는 없었습니다.
- 기기에서 합성 30fps 움직임 영상을 MOTION 모드로 재생해 확인했습니다. HUD에는 요청/적용 모드 MOTION, 실제 경로 모션, 입력 237, 중간 505, 누락 0, 원본 30.0fps, GL 렌더링 121.0fps가 표시됐습니다. 이는 중간 프레임 생성 경로와 통계 표시가 동작한 기능 확인이며, 영상 품질 점수나 주관적인 부드러움의 증명은 아닙니다.
- 테스트 후 보간 설정을 OFF로 복구하고, 기기에 넣은 합성 영상과 테스트 스크린샷 및 로컬 임시 산출물을 삭제했습니다.
- 전체 실제 영상 라이브러리에 대한 검증은 하지 않았고, 보간 시각이 디코더 도착 지터에 영향을 받는 한계와 물리 기기별 시각 품질은 추가 확인이 필요합니다.
- 기기 확인은 합성 테스트 영상에 한정했습니다. 사용자의 전체 영상 라이브러리나 여러 코덱·프레임레이트 조합은 시험하지 않았습니다.
- SurfaceTexture의 타임스탬프 의미는 이미지 생산자에 따라 달라질 수 있습니다. Samsung SM-F971N의 Media3 출력에서는 매칭이 확인됐지만, 다른 기기와 디코더에서도 동일하게 동작한다고 보장하지는 않습니다.
- 보간 진행률은 여전히 최신 프레임 도착 뒤 흐른 시간으로 계산합니다. 따라서 디코더 출력 지터가 보간 위상에 미치는 영향은 이번 변경에서 제거하지 않았습니다.
- 모드 전환 순간 GL 출력과 통계 초기화가 서로 다른 스레드에서 처리되므로, 전환 경계의 한 프레임은 카운터에 일시적으로 반영될 수 있습니다. 장기적으로 누적되는 오류는 코드 리뷰에서 발견되지 않았습니다.
- 같은 위치 A/B 비교 버튼과 짧은 구간 반복 비교는 구현하지 않았습니다.
- 작업 폴더에 Git 저장소가 없어 변경 전 커밋 이력과의 비교는 할 수 없으며, 이 보고서는 이번 작업에서 바꾼 내용을 설명합니다.

## 기기에서 확인할 항목

1. 움직임이 있는 24/30fps 영상을 재생하고 OFF, BLEND, MOTION을 전환합니다.
2. 적용 경로가 선택 모드와 다를 때 HUD에 실제 경로가 표시되는지 봅니다.
3. 보간 중간 카운터가 올라가고, 같은 혼합 결과를 화면 주사마다 반복 표시할 때 중복으로 증가하지 않는지 확인합니다.
4. 시크와 재생 위치 불연속 후 카운터 및 프레임 쌍이 초기화되는지 확인합니다.
5. 일부러 불안정한 입력 또는 빠른 장면에서 누락 카운터와 화면 끊김이 함께 나타나는지 확인합니다.
