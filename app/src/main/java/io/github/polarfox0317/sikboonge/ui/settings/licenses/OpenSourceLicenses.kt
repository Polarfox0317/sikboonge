package io.github.polarfox0317.sikboonge.ui.settings.licenses

/** A document is bundled either as a flat/root licenses asset or an AAR raw resource. */
data class LicenseDocument(
    val title: String,
    val assetPath: String? = null,
    val rawResourceName: String? = null,
) {
    internal val key: String
        get() = if (assetPath != null) "asset:$assetPath" else "raw:$rawResourceName"
}

data class LicenseSource(val label: String, val url: String)

data class OpenSourceLicense(
    val id: String,
    val name: String,
    val version: String,
    val licenseLabel: String,
    val description: String,
    val copyrightNotice: String,
    val documents: List<LicenseDocument>,
    val sources: List<LicenseSource>,
    val components: List<String> = emptyList(),
)

/** Offline notice catalog; selected runtime coordinates include metadata-only BOMs. */
object OpenSourceLicenses {
    val entries: List<OpenSourceLicense> = listOf(
        OpenSourceLicense(
            id = "sikboonge",
            name = "싴붕이",
            version = "앱 버전",
            licenseLabel = "MIT",
            description = "영상에서 오디오를 추출하고 변환·보관하는 앱입니다. 외부 라이브러리와 Google 아이콘은 각자의 라이선스를 따릅니다.",
            copyrightNotice = "Copyright (c) 2026 Polarfox0317",
            documents = listOf(
                LicenseDocument("MIT License", assetPath = "MIT.txt"),
            ),
            sources = listOf(
                LicenseSource("앱 소스", "https://github.com/Polarfox0317/sikboonge"),
            ),
        ),
        OpenSourceLicense(
            id = "androidx",
            name = "AndroidX · Compose · Material 3",
            version = "구성요소별 버전",
            licenseLabel = "Apache-2.0",
            description = "화면과 앱 동작에 필요한 Android 라이브러리입니다.",
            copyrightNotice = "각 AndroidX 원저작자와 기여자의 권리를 유지합니다. 확인한 배포물의 LICENSE 원문에는 별도의 프로젝트 저작권 연도 표기가 없습니다.",
            documents = listOf(
                LicenseDocument("Apache License 2.0", assetPath = "Apache-2.0.txt"),
            ),
            sources = listOf(
                LicenseSource("AndroidX 소스", "https://android.googlesource.com/platform/frameworks/support/"),
            ),
            components = listOf(
                "androidx.activity:activity-compose:1.13.0",
                "androidx.activity:activity-ktx:1.13.0",
                "androidx.activity:activity:1.13.0",
                "androidx.annotation:annotation-experimental:1.5.1",
                "androidx.annotation:annotation-jvm:1.10.0",
                "androidx.annotation:annotation:1.10.0",
                "androidx.arch.core:core-common:2.2.0",
                "androidx.arch.core:core-runtime:2.2.0",
                "androidx.autofill:autofill:1.0.0",
                "androidx.collection:collection-jvm:1.6.0",
                "androidx.collection:collection-ktx:1.6.0",
                "androidx.collection:collection:1.6.0",
                "androidx.compose.animation:animation-android:1.12.0",
                "androidx.compose.animation:animation-core-android:1.12.0",
                "androidx.compose.animation:animation-core:1.12.0",
                "androidx.compose.animation:animation:1.12.0",
                "androidx.compose.foundation:foundation-android:1.12.0",
                "androidx.compose.foundation:foundation-layout-android:1.12.0",
                "androidx.compose.foundation:foundation-layout:1.12.0",
                "androidx.compose.foundation:foundation:1.12.0",
                "androidx.compose.material3.adaptive:adaptive-android:1.3.0",
                "androidx.compose.material3.adaptive:adaptive:1.3.0",
                "androidx.compose.material3:material3-adaptive-navigation-suite-android:1.5.0",
                "androidx.compose.material3:material3-adaptive-navigation-suite:1.5.0",
                "androidx.compose.material3:material3-android:1.5.0",
                "androidx.compose.material3:material3-ripple-android:1.5.0",
                "androidx.compose.material3:material3-ripple:1.5.0",
                "androidx.compose.material3:material3:1.5.0",
                "androidx.compose.material:material-ripple-android:1.12.0",
                "androidx.compose.material:material-ripple:1.12.0",
                "androidx.compose.runtime:runtime-android:1.13.0",
                "androidx.compose.runtime:runtime-annotation-android:1.13.0",
                "androidx.compose.runtime:runtime-annotation:1.13.0",
                "androidx.compose.runtime:runtime-retain-android:1.13.0",
                "androidx.compose.runtime:runtime-retain:1.13.0",
                "androidx.compose.runtime:runtime-saveable-android:1.13.0",
                "androidx.compose.runtime:runtime-saveable:1.13.0",
                "androidx.compose.runtime:runtime:1.13.0",
                "androidx.compose.ui:ui-android:1.13.0",
                "androidx.compose.ui:ui-geometry-android:1.13.0",
                "androidx.compose.ui:ui-geometry:1.13.0",
                "androidx.compose.ui:ui-graphics-android:1.13.0",
                "androidx.compose.ui:ui-graphics:1.13.0",
                "androidx.compose.ui:ui-text-android:1.13.0",
                "androidx.compose.ui:ui-text:1.13.0",
                "androidx.compose.ui:ui-tooling-preview-android:1.13.0",
                "androidx.compose.ui:ui-tooling-preview:1.13.0",
                "androidx.compose.ui:ui-unit-android:1.13.0",
                "androidx.compose.ui:ui-unit:1.13.0",
                "androidx.compose.ui:ui-util-android:1.13.0",
                "androidx.compose.ui:ui-util:1.13.0",
                "androidx.compose.ui:ui:1.13.0",
                "androidx.concurrent:concurrent-futures:1.2.0",
                "androidx.core:core-ktx:1.19.1",
                "androidx.core:core-viewtree:1.0.0",
                "androidx.core:core:1.19.1",
                "androidx.customview:customview-poolingcontainer:1.0.0",
                "androidx.emoji2:emoji2:1.7.0",
                "androidx.exifinterface:exifinterface:1.3.6",
                "androidx.graphics:graphics-path:1.1.0",
                "androidx.graphics:graphics-shapes-android:1.0.1",
                "androidx.graphics:graphics-shapes:1.0.1",
                "androidx.interpolator:interpolator:1.0.0",
                "androidx.lifecycle:lifecycle-common-java8:2.11.1",
                "androidx.lifecycle:lifecycle-common-jvm:2.11.1",
                "androidx.lifecycle:lifecycle-common:2.11.1",
                "androidx.lifecycle:lifecycle-livedata-core:2.11.1",
                "androidx.lifecycle:lifecycle-process:2.11.1",
                "androidx.lifecycle:lifecycle-runtime-android:2.11.1",
                "androidx.lifecycle:lifecycle-runtime-compose-android:2.11.1",
                "androidx.lifecycle:lifecycle-runtime-compose:2.11.1",
                "androidx.lifecycle:lifecycle-runtime-ktx-android:2.11.1",
                "androidx.lifecycle:lifecycle-runtime-ktx:2.11.1",
                "androidx.lifecycle:lifecycle-runtime:2.11.1",
                "androidx.lifecycle:lifecycle-service:2.11.1",
                "androidx.lifecycle:lifecycle-viewmodel-android:2.11.1",
                "androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.1",
                "androidx.lifecycle:lifecycle-viewmodel-savedstate-android:2.11.1",
                "androidx.lifecycle:lifecycle-viewmodel-savedstate:2.11.1",
                "androidx.lifecycle:lifecycle-viewmodel:2.11.1",
                "androidx.media:media:1.7.0",
                "androidx.navigation3:navigation3-runtime-android:1.2.2",
                "androidx.navigation3:navigation3-runtime:1.2.2",
                "androidx.navigation3:navigation3-ui-android:1.2.2",
                "androidx.navigation3:navigation3-ui:1.2.2",
                "androidx.navigationevent:navigationevent-android:1.2.0",
                "androidx.navigationevent:navigationevent-compose-android:1.2.0",
                "androidx.navigationevent:navigationevent-compose:1.2.0",
                "androidx.navigationevent:navigationevent:1.2.0",
                "androidx.profileinstaller:profileinstaller:1.4.0",
                "androidx.savedstate:savedstate-android:1.5.0",
                "androidx.savedstate:savedstate-compose-android:1.5.0",
                "androidx.savedstate:savedstate-compose:1.5.0",
                "androidx.savedstate:savedstate-ktx:1.5.0",
                "androidx.savedstate:savedstate:1.5.0",
                "androidx.startup:startup-runtime:1.1.1",
                "androidx.tracing:tracing:1.2.0",
                "androidx.versionedparcelable:versionedparcelable:1.1.1",
                "androidx.window:window-core-android:1.5.0",
                "androidx.window:window-core:1.5.0",
                "androidx.window:window:1.5.0",
            ),
        ),
        OpenSourceLicense(
            id = "media3",
            name = "AndroidX Media3",
            version = "1.12.0-rc01",
            licenseLabel = "Apache-2.0",
            description = "오디오 재생, 미디어 세션과 재생 데이터 처리를 제공합니다. 시스템 썸네일 처리를 위한 이벤트 전달 코드 일부를 가져와 수정했습니다.",
            copyrightNotice = "AndroidX Media3 원저작자와 기여자의 권리를 유지합니다. 가져온 ForwardingListener 코드: Copyright 2021 The Android Open Source Project.",
            documents = listOf(
                LicenseDocument("Apache License 2.0", assetPath = "Apache-2.0.txt"),
                LicenseDocument("가져온 리스너 코드의 출처·수정 고지", assetPath = "notices/Media3-PortedCode.txt"),
            ),
            sources = listOf(
                LicenseSource("Media3 1.12.0-rc01 런타임 소스", "https://github.com/androidx/media/tree/1.12.0-rc01"),
                LicenseSource("ForwardingListener 포팅 원전 (1.9.3)", "https://github.com/androidx/media/blob/1.9.3/libraries/common/src/main/java/androidx/media3/common/ForwardingPlayer.java"),
            ),
            components = listOf(
                "androidx.media3:media3-common:1.12.0-rc01",
                "androidx.media3:media3-container:1.12.0-rc01",
                "androidx.media3:media3-database:1.12.0-rc01",
                "androidx.media3:media3-datasource:1.12.0-rc01",
                "androidx.media3:media3-decoder:1.12.0-rc01",
                "androidx.media3:media3-exoplayer:1.12.0-rc01",
                "androidx.media3:media3-extractor:1.12.0-rc01",
                "androidx.media3:media3-session:1.12.0-rc01",
            ),
        ),
        OpenSourceLicense(
            id = "kotlin",
            name = "Kotlin 표준 라이브러리",
            version = "2.5.0",
            licenseLabel = "Apache-2.0",
            description = "Kotlin 코드의 표준 함수와 JVM 실행 지원을 제공합니다.",
            copyrightNotice = "저작권은 JetBrains 및 각 원저작자에게 있습니다. 전체 원문과 근거는 함께 제공되는 문서를 참조하세요.",
            documents = listOf(
                LicenseDocument("Apache License 2.0", assetPath = "Apache-2.0.txt"),
                LicenseDocument("Kotlin 배포 저작권·NOTICE", assetPath = "notices/Kotlin.txt"),
            ),
            sources = listOf(
                LicenseSource("Kotlin 2.5.0 소스", "https://github.com/JetBrains/kotlin/tree/v2.5.0"),
            ),
            components = listOf(
                "org.jetbrains.kotlin:kotlin-stdlib:2.5.0",
            ),
        ),
        OpenSourceLicense(
            id = "coroutines",
            name = "Kotlin coroutines",
            version = "1.11.0",
            licenseLabel = "Apache-2.0",
            description = "변환·다운로드와 화면 상태 처리를 비동기로 실행합니다.",
            copyrightNotice = "저작권은 JetBrains 및 coroutines 원저작자에게 있습니다.",
            documents = listOf(
                LicenseDocument("Apache License 2.0", assetPath = "Apache-2.0.txt"),
                LicenseDocument("coroutines 배포 근거", assetPath = "notices/Coroutines.txt"),
            ),
            sources = listOf(
                LicenseSource("coroutines 1.11.0 소스", "https://github.com/Kotlin/kotlinx.coroutines/tree/1.11.0"),
            ),
            components = listOf(
                "org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0",
                "org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.11.0",
                "org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0",
                "org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0",
            ),
        ),
        OpenSourceLicense(
            id = "serialization",
            name = "Kotlin serialization",
            version = "1.7.3",
            licenseLabel = "Apache-2.0",
            description = "탐색과 저장 상태에서 사용하는 직렬화 기본 타입을 제공합니다.",
            copyrightNotice = "저작권은 JetBrains 및 serialization 원저작자에게 있습니다.",
            documents = listOf(
                LicenseDocument("Apache License 2.0", assetPath = "Apache-2.0.txt"),
                LicenseDocument("serialization 배포 근거", assetPath = "notices/Serialization.txt"),
            ),
            sources = listOf(
                LicenseSource("serialization 1.7.3 소스", "https://github.com/Kotlin/kotlinx.serialization/tree/v1.7.3"),
            ),
            components = listOf(
                "org.jetbrains.kotlinx:kotlinx-serialization-bom:1.7.3",
                "org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.7.3",
                "org.jetbrains.kotlinx:kotlinx-serialization-core:1.7.3",
            ),
        ),
        OpenSourceLicense(
            id = "jetbrains-annotations",
            name = "JetBrains Java annotations",
            version = "23.0.0",
            licenseLabel = "Apache-2.0",
            description = "널 가능성과 API 계약을 표시하는 주석 타입을 제공합니다.",
            copyrightNotice = "Copyright 2000-2021 JetBrains s.r.o.",
            documents = listOf(
                LicenseDocument("Apache License 2.0", assetPath = "Apache-2.0.txt"),
                LicenseDocument("배포 메타데이터와 저작권", assetPath = "notices/JetBrains-Annotations.txt"),
            ),
            sources = listOf(
                LicenseSource("23.0.0 소스", "https://github.com/JetBrains/java-annotations/tree/23.0.0"),
            ),
            components = listOf(
                "org.jetbrains:annotations:23.0.0",
            ),
        ),
        OpenSourceLicense(
            id = "jspecify",
            name = "JSpecify annotations",
            version = "1.0.0",
            licenseLabel = "Apache-2.0",
            description = "AndroidX 등에서 사용하는 널 가능성 주석 타입을 제공합니다.",
            copyrightNotice = "Copyright 2018-2020 The JSpecify Authors.",
            documents = listOf(
                LicenseDocument("Apache License 2.0", assetPath = "Apache-2.0.txt"),
                LicenseDocument("배포 메타데이터와 저작권", assetPath = "notices/JSpecify.txt"),
            ),
            sources = listOf(
                LicenseSource("1.0.0 소스", "https://github.com/jspecify/jspecify/tree/v1.0.0"),
            ),
            components = listOf(
                "org.jspecify:jspecify:1.0.0",
            ),
        ),
        OpenSourceLicense(
            id = "guava",
            name = "Guava · failureaccess · listenablefuture",
            version = "33.3.1-android / 1.0.2 / 9999.0-empty-to-avoid-conflict-with-guava",
            licenseLabel = "Apache-2.0",
            description = "Media3와 AndroidX가 사용하는 컬렉션 및 Future 지원을 제공합니다.",
            copyrightNotice = "Copyright (C) 2007 The Guava Authors",
            documents = listOf(
                LicenseDocument("Apache License 2.0", assetPath = "Apache-2.0.txt"),
                LicenseDocument("Guava 배포 메타데이터와 저작권", assetPath = "notices/Guava.txt"),
            ),
            sources = listOf(
                LicenseSource("Guava 33.3.1 소스", "https://github.com/google/guava/tree/v33.3.1"),
                LicenseSource("failureaccess 1.0.2 배포", "https://repo.maven.apache.org/maven2/com/google/guava/failureaccess/1.0.2/"),
            ),
            components = listOf(
                "com.google.guava:failureaccess:1.0.2",
                "com.google.guava:guava:33.3.1-android",
                "com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava",
            ),
        ),
        OpenSourceLicense(
            id = "smart-exception",
            name = "Smart Exception Java · Common",
            version = "0.2.1",
            licenseLabel = "BSD-3-Clause",
            description = "FFmpegKit의 Java 예외와 스택 추적 처리를 지원합니다.",
            copyrightNotice = "Copyright (c) 2021, Taner Sener\nCopyright (c) 2022, Taner Sener\nAll rights reserved.",
            documents = listOf(
                LicenseDocument("Java 원본 BSD-3-Clause 헤더", assetPath = "notices/SmartException-Java.txt"),
                LicenseDocument("Common 원본 BSD-3-Clause 헤더", assetPath = "notices/SmartException-Common.txt"),
            ),
            sources = listOf(
                LicenseSource("Java 0.2.1 원본 소스 JAR", "https://repo.maven.apache.org/maven2/com/arthenica/smart-exception-java/0.2.1/smart-exception-java-0.2.1-sources.jar"),
                LicenseSource("Common 0.2.1 원본 소스 JAR", "https://repo.maven.apache.org/maven2/com/arthenica/smart-exception-common/0.2.1/smart-exception-common-0.2.1-sources.jar"),
                LicenseSource("원본 저장소", "https://github.com/tanersener/smart-exception"),
            ),
            components = listOf(
                "com.arthenica:smart-exception-common:0.2.1",
                "com.arthenica:smart-exception-java:0.2.1",
            ),
        ),
        OpenSourceLicense(
            id = "ffmpegkit",
            name = "FFmpegKit Audio",
            version = "8.1.9",
            licenseLabel = "LGPL-3.0-or-later · 구성 라이브러리별 라이선스",
            description = "FFmpeg를 Android에서 실행하여 오디오 추출과 변환을 처리합니다.",
            copyrightNotice = "Copyright (c) 2018-2021 Taner Sener\nCopyright (c) 2018-2022 Taner Sener",
            documents = listOf(
                LicenseDocument("AAR LGPL 원문", rawResourceName = "license"),
                LicenseDocument("GNU GPL 3.0 (LGPL 3.0과 함께 읽는 원문)", assetPath = "GPL-3.0.txt"),
                LicenseDocument("AAR 원본 소스 안내 (이전 링크)", rawResourceName = "source"),
                LicenseDocument("고정 소스 저작권 헤더", assetPath = "native/ffmpegkit/NOTICES.txt"),
                LicenseDocument("현재 소스와 재링크 안내", assetPath = "Source-and-relinking.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 릴리스 소스", "https://github.com/ffmpegkit-maintained/ffmpeg/tree/469e560b89a9ba4cab357d2c306c676b0c611745"),
                LicenseSource("Android 8.1.9 LTS 릴리스", "https://github.com/ffmpegkit-maintained/ffmpeg/releases/tag/v8.1.9-lts-android"),
            ),
            components = listOf(
                "dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.9",
            ),
        ),
        OpenSourceLicense(
            id = "ffmpeg",
            name = "FFmpeg",
            version = "n8.1.3",
            licenseLabel = "LGPL-3.0-or-later (이 AAR의 version3 구성)",
            description = "영상·오디오 형식을 읽고 쓰며 코덱과 필터 처리를 수행합니다.",
            copyrightNotice = "copyright (c) 2001 Fabrice Bellard; 나머지 원저작자 헤더는 고정 소스 안내에 보존합니다.",
            documents = listOf(
                LicenseDocument("GNU LGPL 3.0", assetPath = "LGPL-3.0.txt"),
                LicenseDocument("GNU GPL 3.0", assetPath = "GPL-3.0.txt"),
                LicenseDocument("FFmpeg 라이선스 구성 설명", assetPath = "native/ffmpeg/LICENSE.md.txt"),
                LicenseDocument("고정 소스 저작권 헤더", assetPath = "native/ffmpeg/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 FFmpeg 소스", "https://github.com/arthenica/FFmpeg/tree/1041abdc962f4cc4f394aa8de9dc5236c0c3b9e7"),
                LicenseSource("FFmpeg 프로젝트", "https://ffmpeg.org/"),
            ),
            components = listOf(
                "libavcodec",
                "libavdevice",
                "libavfilter",
                "libavformat",
                "libavutil",
                "libswresample",
                "libswscale",
            ),
        ),
        OpenSourceLicense(
            id = "lame",
            name = "LAME",
            version = "3.100",
            licenseLabel = "LGPL-2.0-or-later",
            description = "FFmpegKit에서 MP3 오디오를 인코딩하는 라이브러리입니다.",
            copyrightNotice = "Copyright (c) 1999 Mark Taylor",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_lame"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/lame/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/lame/tree/b8f6b9e0fdbfb6fecfc106e8d24af240eac44b22"),
            ),
        ),
        OpenSourceLicense(
            id = "libilbc",
            name = "libilbc",
            version = "3.0.4",
            licenseLabel = "BSD-3-Clause",
            description = "FFmpegKit의 iLBC 음성 코덱을 지원합니다.",
            copyrightNotice = "Copyright (c) 2013, The WebRTC project authors. All rights reserved.",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_libilbc"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/libilbc/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/libilbc/tree/69558ee2742ded791df965a650225941e9c52661"),
            ),
        ),
        OpenSourceLicense(
            id = "libvorbis",
            name = "libvorbis",
            version = "1.3.7",
            licenseLabel = "BSD-3-Clause",
            description = "FFmpegKit의 Vorbis 오디오 코덱을 지원합니다.",
            copyrightNotice = "Copyright (c) 2002-2020 Xiph.org Foundation",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_libvorbis"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/libvorbis/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/vorbis/tree/0c55fa38933fd4bdb7db7c298b27e7bf2f2c5e98"),
            ),
        ),
        OpenSourceLicense(
            id = "opencore-amr",
            name = "opencore-amr",
            version = "0.1.6",
            licenseLabel = "Apache-2.0",
            description = "FFmpegKit의 AMR 음성 코덱을 지원합니다.",
            copyrightNotice = "Copyright (C) 2009 PacketVideo",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_opencore_amr"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/opencore-amr/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/opencore-amr/tree/9a69897bf0373359bcd623fd3588cc3935be9b28"),
            ),
        ),
        OpenSourceLicense(
            id = "opus",
            name = "Opus",
            version = "1.4",
            licenseLabel = "BSD-3-Clause · 원본 특허 안내",
            description = "FFmpegKit의 Opus 오디오 코덱을 지원합니다.",
            copyrightNotice = "Copyright 2001-2011 Xiph.Org, Skype Limited, Octasic, Jean-Marc Valin, Timothy B. Terriberry, CSIRO, Gregory Maxwell, Mark Borgerding, Erik de Castro Lopo",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_opus"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/opus/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/opus/tree/ae8e6c1aec8afee0efda5cc50fb5cb1cab705e9f"),
            ),
        ),
        OpenSourceLicense(
            id = "shine",
            name = "Shine",
            version = "3.1.1",
            licenseLabel = "LGPL-2.0-or-later",
            description = "고정 소수점 계산으로 MP3 오디오를 인코딩합니다.",
            copyrightNotice = "저작권·저자 표기는 고정 소스 원문을 참조하세요. 라이선스 문서의 FSF 저작권은 라이브러리 저작권과 구분합니다.",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_shine"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/shine/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/shine/tree/97f188efc3dc90315b79a2af1f477c0c18d85e82"),
            ),
        ),
        OpenSourceLicense(
            id = "soxr",
            name = "SoX Resampler",
            version = "0.1.3",
            licenseLabel = "LGPL-2.1-or-later",
            description = "오디오의 샘플레이트를 변환합니다.",
            copyrightNotice = "Copyright (c) 2007-18 robs@users.sourceforge.net",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_soxr"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/soxr/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/soxr/tree/6e80f8b597c92afd3edf7e714a3b8d7b4534213d"),
            ),
        ),
        OpenSourceLicense(
            id = "speex",
            name = "Speex",
            version = "1.2.1",
            licenseLabel = "BSD-3-Clause",
            description = "FFmpegKit의 Speex 음성 코덱을 지원합니다.",
            copyrightNotice = "Copyright 2002-2008 Xiph.org Foundation; Copyright 2002-2008 Jean-Marc Valin; Copyright 2005-2007 Analog Devices Inc.; Copyright 2005-2008 Commonwealth Scientific and Industrial Research Organisation (CSIRO)",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_speex"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/speex/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/speex/tree/b477035f035570053c033adc1dca6c5c1ea75125"),
            ),
        ),
        OpenSourceLicense(
            id = "twolame",
            name = "TwoLAME",
            version = "0.4.0",
            licenseLabel = "LGPL-2.1-or-later",
            description = "MPEG Audio Layer II 오디오를 인코딩합니다.",
            copyrightNotice = "Copyright (C) 2001-2004 Michael Cheng\nCopyright (C) 2004-2018 The TwoLAME Project",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_twolame"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/twolame/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/twolame/tree/bec4069996479aa1aa9d9e7fa32c33135b3a2047"),
            ),
        ),
        OpenSourceLicense(
            id = "vo-amrwbenc",
            name = "VisualOn AMR-WB encoder",
            version = "0.1.3",
            licenseLabel = "Apache-2.0",
            description = "AMR-WB 음성을 인코딩합니다.",
            copyrightNotice = "Copyright 2003-2010 VisualOn\nCopyright (c) 2005-2008, The Android Open Source Project",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_vo_amrwbenc"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/vo-amrwbenc/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/vo-amrwbenc/tree/459ccba7cd5592391ff5cf6477ef7882d3bedcec"),
            ),
        ),
        OpenSourceLicense(
            id = "cpu-features",
            name = "Google cpu_features",
            version = "0.8.0",
            licenseLabel = "Apache-2.0 및 원문 부가 고지",
            description = "네이티브 코드에서 사용할 CPU 기능을 판별합니다.",
            copyrightNotice = "Copyright 2017 Google LLC",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_cpu_features"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/cpu-features/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/cpu_features/tree/936b9ab5515dead115606559502e3864958f7f6e"),
            ),
        ),
        OpenSourceLicense(
            id = "libogg",
            name = "libogg",
            version = "1.3.5",
            licenseLabel = "BSD-3-Clause",
            description = "Ogg 오디오 컨테이너를 처리하는 라이브러리입니다.",
            copyrightNotice = "Copyright (c) 2002, Xiph.org Foundation",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_libogg"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/libogg/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/ogg/tree/65b355cc20171010ecabf245e7b339aeab8ddbb9"),
            ),
        ),
        OpenSourceLicense(
            id = "libsndfile",
            name = "libsndfile",
            version = "1.2.0",
            licenseLabel = "LGPL-2.1-or-later · 구성 소스별 부가 고지",
            description = "오디오 파일을 읽고 쓰는 라이브러리입니다.",
            copyrightNotice = "저작권은 libsndfile의 각 원저작자에게 있습니다. 원본 소스 헤더를 보존합니다.",
            documents = listOf(
                LicenseDocument("AAR 원본 라이선스·고지", rawResourceName = "license_libsndfile"),
                LicenseDocument("고정 소스 저작권·NOTICE", assetPath = "native/libsndfile/NOTICES.txt"),
            ),
            sources = listOf(
                LicenseSource("고정 원본 소스", "https://github.com/arthenica/libsndfile/tree/3c0916defca5a2e9a041b7a8400a9af18860cc32"),
            ),
        ),
        OpenSourceLicense(
            id = "libiconv",
            name = "GNU libiconv · libcharset",
            version = "1.17",
            licenseLabel = "LGPL-2.1-or-later (라이브러리) · GPL-3.0 원문 보존",
            description = "영상과 오디오의 메타데이터에 사용하는 문자 인코딩을 변환합니다.",
            copyrightNotice = "Copyright (C) 1999-2008, 2011, 2016, 2018, 2020, 2022 Free Software Foundation, Inc.\nCopyright (C) 2000-2006, 2008-2019 Free Software Foundation, Inc.",
            documents = listOf(
                LicenseDocument("고정 소스 COPYING.LIB", assetPath = "native/libiconv/COPYING.LIB.txt"),
                LicenseDocument("고정 소스 라이선스 구분 README", assetPath = "native/libiconv/README.txt"),
                LicenseDocument("고정 소스 저작권 헤더", assetPath = "native/libiconv/NOTICES.txt"),
                LicenseDocument("AAR 원본 GPL 고지 (변경 없이 보존)", rawResourceName = "license_libiconv"),
            ),
            sources = listOf(
                LicenseSource("libiconv 1.17 고정 소스", "https://github.com/arthenica/libiconv/tree/4b9c27bec873392533dd3ef309cd62962a644e18"),
                LicenseSource("실제 빌드 레시피", "https://github.com/ffmpegkit-maintained/ffmpeg/tree/12fd7ca207444e98015e7d24cd91c31abce34c31/android-8.1-lts/scripts/android/libiconv.sh"),
            ),
            components = listOf(
                "libiconv",
                "libcharset",
            ),
        ),
        OpenSourceLicense(
            id = "tdlib",
            name = "TDLib Android Core",
            version = "0.1.3 / TDLib 1.8.71",
            licenseLabel = "BSL-1.0",
            description = "Telegram 통신을 위한 Java/JNI 코어입니다. 커뮤니티가 제공하는 Android 패키지를 사용합니다.",
            copyrightNotice = "TDLib 원저작자와 기여자의 권리를 유지합니다. 배포된 네이티브 라이브러리는 TDLib 커밋 e7ac61dd6940에서 빌드됐습니다.",
            documents = listOf(
                LicenseDocument("Boost Software License 1.0", assetPath = "BSL-1.0.txt"),
                LicenseDocument("원본 POM과 바이너리 근거", assetPath = "notices/TDLib.txt"),
            ),
            sources = listOf(
                LicenseSource("TDLib 1.8.71 원본 소스", "https://github.com/tdlib/td/tree/e7ac61dd69409c31b3c8c7367b33b07eecce701f"),
                LicenseSource("Core 0.1.3 배포 메타데이터", "https://repo.maven.apache.org/maven2/io/github/tdlib-android/core/0.1.3/core-0.1.3.pom"),
            ),
            components = listOf(
                "io.github.tdlib-android:core:0.1.3",
            ),
        ),
        OpenSourceLicense(
            id = "openssl",
            name = "OpenSSL (TDLib 네이티브 구성)",
            version = "3.5.9",
            licenseLabel = "Apache-2.0",
            description = "TDLib의 네이티브 코드에서 암호화와 보안 통신을 지원합니다.",
            copyrightNotice = "The OpenSSL Project Authors",
            documents = listOf(
                LicenseDocument("OpenSSL 3.5.9 원본 라이선스", assetPath = "native/openssl/LICENSE.txt"),
            ),
            sources = listOf(
                LicenseSource("OpenSSL 3.5.9 라이선스", "https://github.com/openssl/openssl/blob/openssl-3.5.9/LICENSE.txt"),
            ),
        ),
        OpenSourceLicense(
            id = "libcxx",
            name = "LLVM libc++ · libc++abi",
            version = "AAR 공유 런타임 / LLVM d8003a456d14",
            licenseLabel = "Apache-2.0 WITH LLVM-exception · 원문 부가 라이선스",
            description = "FFmpegKit의 네이티브 코드에 필요한 C++ 공유 런타임입니다.",
            copyrightNotice = "원문에 기록된 LLVM Team, University of Illinois at Urbana-Champaign 및 각 원저작자의 권리를 유지합니다.",
            documents = listOf(
                LicenseDocument("LLVM libc++ 원본 라이선스와 예외", assetPath = "native/libcxx/LICENSE.txt"),
            ),
            sources = listOf(
                LicenseSource("컴파일러 식별자에 대응하는 libc++ 원문", "https://android.googlesource.com/toolchain/llvm-project/+/d8003a456d14a3deb8054cdaa529ffbf02d9b262/libcxx/LICENSE.TXT"),
            ),
        ),
        OpenSourceLicense(
            id = "android-platform",
            name = "Android 플랫폼 미디어·zlib",
            version = "기기 제공 (고정 버전 아님)",
            licenseLabel = "플랫폼 제공 · zlib 고지",
            description = "기기에서 제공하는 zlib와 미디어 API를 사용합니다. 별도의 zlib 바이너리는 앱에 포함하지 않습니다.",
            copyrightNotice = "zlib 원저작자 Jean-loup Gailly와 Mark Adler. 기기 플랫폼별 원문이 적용됩니다.",
            documents = listOf(
                LicenseDocument("zlib 원본 고지와 시스템 링크 근거", assetPath = "native/zlib/NOTICE.txt"),
            ),
            sources = listOf(
                LicenseSource("Android 플랫폼 zlib 소스", "https://android.googlesource.com/platform/external/zlib/"),
            ),
            components = listOf(
                "libz.so (기기 제공)",
                "Android MediaCodec (기기 제공)",
            ),
        ),
        OpenSourceLicense(
            id = "material-icons",
            name = "Google Material Symbols · Icons",
            version = "앱에 포함된 SVG 스냅샷",
            licenseLabel = "Apache-2.0",
            description = "Google SVG 도형을 Android 벡터로 변환해 버튼과 탐색 아이콘에 사용합니다. 프로젝트 고유 마스코트와 단색 런처 도형은 별도입니다.",
            copyrightNotice = "Google Material Symbols / Material Icons 원저작자. 개별 SVG에 저작권 연도 표기가 없어 연도를 추가하지 않았습니다.",
            documents = listOf(
                LicenseDocument("Apache License 2.0", assetPath = "Apache-2.0.txt"),
                LicenseDocument("아이콘별 원본 URL과 변경 고지", assetPath = "notices/Material-Icons.txt"),
            ),
            sources = listOf(
                LicenseSource("Material Icons 원본", "https://github.com/google/material-design-icons"),
            ),
        ),
        OpenSourceLicense(
            id = "es-hangul",
            name = "es-hangul",
            version = "Kotlin port · 920119b",
            licenseLabel = "MIT",
            description = "한글 초성 검색에 사용합니다.",
            copyrightNotice = "Copyright (c) 2024 Viva Republica, Inc",
            documents = listOf(
                LicenseDocument("MIT License", assetPath = "es-hangul.txt"),
                LicenseDocument("Kotlin 포팅 출처·수정 고지", assetPath = "notices/es-hangul-Port.txt"),
            ),
            sources = listOf(
                LicenseSource("getChoseong 고정 원본", "https://github.com/toss/es-hangul/blob/920119b/src/core/getChoseong/getChoseong.ts"),
                LicenseSource("es-hangul 저장소", "https://github.com/toss/es-hangul"),
            ),
        ),
    )

    private val nativeParents = mapOf(
        "ffmpegkit" to setOf(
            "ffmpeg", "lame", "libilbc", "libvorbis", "opencore-amr", "opus", "shine",
            "soxr", "speex", "twolame", "vo-amrwbenc", "cpu-features", "libogg",
            "libsndfile", "libiconv", "libcxx",
        ),
        "tdlib" to setOf("openssl"),
    )

    fun find(id: String): OpenSourceLicense? = entries.firstOrNull { it.id == id }

    internal fun parentOf(id: String): OpenSourceLicense? =
        nativeParents.entries.firstOrNull { id in it.value }?.key?.let(::find)

    internal fun childrenOf(id: String): List<OpenSourceLicense> {
        val childIds = nativeParents[id].orEmpty()
        return entries.filter { it.id in childIds }
    }

    internal fun sections(): List<LicenseSection> = listOf(
        LicenseSection("included", "앱에 포함된 라이브러리", entries.filter {
            it.id != "sikboonge" && it.id != "android-platform" && parentOf(it.id) == null
        }),
        LicenseSection("app", "앱 라이선스", listOfNotNull(find("sikboonge"))),
        LicenseSection("platform", "기기 제공", listOfNotNull(find("android-platform"))),
    )

    internal fun search(query: String): List<OpenSourceLicense> {
        val terms = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        return entries.filter { entry ->
            val fields = listOf(entry.name, entry.id, entry.licenseLabel) + entry.components
            terms.all { term -> fields.any { it.contains(term, ignoreCase = true) } }
        }
    }
}

internal data class LicenseSection(
    val id: String,
    val title: String,
    val entries: List<OpenSourceLicense>,
)
