# Minimal TV - Android IPTV application

![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-blue) ![Android](https://img.shields.io/badge/Android-15-green) ![Gradle](https://img.shields.io/badge/Gradle-8.9-blue) ![Android Studio](https://img.shields.io/badge/Android%20Studio-2024.2-blue?style=flat-square&logo=androidstudio&logoColor=white)


<img width="256" height="256" alt="icon" src="https://github.com/user-attachments/assets/0211dcff-dc75-4376-8172-2e69b1f9c512" />

Minimal TV는 Media3와 LibVLC를 사용하는 Android 모바일·Android TV IPTV 플레이어입니다. Android 8.0 이상에서 실행되며, Android 15(API 35)에 최적화되어 있습니다.

## 주요 기능

* 플레이리스트 및 EPG 지원
* HLS 재생, 현재 엔진 표시, LibVLC 우선 재생 옵션
* M3U 채널별 Referer·User-Agent 전달 (`#EXTVLCOPT`)
* Android TV 리모컨 탐색 및 Live Channels 연동
* 즐겨찾기 및 최근 시청 목록
* 백그라운드 자동 갱신(WorkManager)
* 채널 검색 및 필터
* Edge-to-Edge 전체 화면 지원
* 언어변경 옵션

## 앱 업데이트

정식 모바일·TV 버전은 앱을 열 때 하루 한 번 GitHub 최신 정식 릴리스를 확인합니다. 자동 확인은 앱 업데이트 화면에서 끌 수 있습니다.
모바일은 설정 → 앱 업데이트, TV는 왼쪽 메뉴 → 앱 업데이트에서 직접 확인할 수 있습니다.
설치 버튼을 누르면 기기에 맞는 APK의 SHA-256, 앱 ID, 버전 및 서명을 검증하고 안드로이드 설치 화면을 엽니다.
설치 권한이 없는 경우 기기의 설정 화면에서 허용해야 하며, 자동 설치는 하지 않습니다.
기존 v1.0.7에서는 처음 한 번 v1.0.8 APK를 직접 설치해야 합니다.

## JSON 재생목록

플레이리스트 추가 화면에서 M3U·M3U8·JSON 파일을 선택하거나 원본 Raw URL을 입력할 수 있습니다. 원격 형식은 URL 확장자와 관계없이 응답 본문으로 판단합니다.

- `tv.json`의 스트림 주소와 카테고리, 채널 설명을 읽습니다. `stream_type: hls`인 채널은 URL에 `.m3u8`이 없어도 HLS로 재생을 시도합니다.
- `channels.json`의 채널 별칭을 등록된 M3U 채널과 매칭합니다. 여러 주소가 일치하면 채널 옆 메뉴에서 대체 스트림을 선택할 수 있습니다. 매칭되지 않은 채널은 재생 불가로 표시합니다.
- 원격 갱신에 실패하면 이전 채널 목록을 사용합니다. 기존 버전 4·5 데이터베이스는 버전 6으로 이전됩니다.
- HEVC 스트림의 실제 재생 여부는 Android 기기에서 지원하는 디코더와 스트림 형식에 따라 달라집니다.

## 프로젝트 구조

```text
com.example.minimaltv
├── data
│   ├── local       # Room 데이터베이스, 설정 저장소
│   ├── model       # Playlist, Channel, EpgProgram
│   ├── parser      # M3U 및 EPG 파서
│   └── worker      # 백그라운드 업데이트 Worker
├── player          # ExoPlayer 관련 재생 관리
├── ui
│   ├── channel     # 채널 목록 및 검색 화면
│   ├── favorites   # 즐겨찾기 화면
│   ├── player      # 재생 화면 및 컨트롤
│   ├── playlist    # 플레이리스트 관리 화면
│   ├── settings    # 앱 설정 화면
│   └── theme       # Material 3 테마
└── MainActivity.kt # 앱 진입점 및 내비게이션
```

## 기술 스택

![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-7f52ff?style=flat-square&logo=jetbrains&logoColor=white) ![Media3](https://img.shields.io/badge/Androidx%20Media3-339933?style=flat-square&logo=android&logoColor=white) ![ExoPlayer](https://img.shields.io/badge/ExoPlayer-000000?style=flat-square&logo=google&logoColor=white) ![WorkManager](https://img.shields.io/badge/WorkManager-3DDC84?style=flat-square&logo=android&logoColor=white) ![Room](https://img.shields.io/badge/Room-3DDC84?style=flat-square&logo=sqlite&logoColor=white) ![Kotlin](https://img.shields.io/badge/Kotlin-0095D5?style=flat-square&logo=kotlin&logoColor=white) ![Android 15](https://img.shields.io/badge/Android%2015-3DDC84?style=flat-square&logo=android&logoColor=white)

* Android Jetpack Compose
* Androidx Media3 / ExoPlayer
* WorkManager
* Room
* Kotlin 2.0.21
* Target SDK 35

## 빌드 및 실행

### 1. 프로젝트 복제
```bash
git clone https://github.com/Michael09011/MinimalTV-Mobile.git
cd MinimalTV-Mobile
```

### 2. Android Studio
1. Android Studio에서 프로젝트를 엽니다.
2. Gradle Sync가 완료되면 `Run 'app'` 버튼을 클릭합니다.

### 3. CLI 빌드
```bash
./gradlew :app:assembleMobileDebug :app:assembleTvDebug
```

## 시스템 요구 사항

* Android 8.0 이상
* Kotlin 2.0.21
* Gradle 8.9 (래퍼)

## 라이선스

Minimal TV 본체 코드는 [MIT 라이선스](LICENSE)로 배포합니다. LibVLC 및 AndroidX 등
외부 라이브러리에는 각자의 라이선스가 적용됩니다. [외부 라이브러리 고지 및 LibVLC 교체 빌드 안내](THIRD_PARTY_NOTICES.md)를 참고하세요.

Copyright © 2026 Michael.
