package io.github.polarfox0317.sikboonge.update

/** Offline post-update notes; acknowledging the dialog supplies the new last-seen code. */
internal fun pendingBundledChangelog(
    currentCode: Long,
    lastSeenCode: Long,
    isUpdatedInstall: Boolean,
): List<ReleaseNoteBlock>? {
    if (currentCode <= lastSeenCode || (!isUpdatedInstall && lastSeenCode == 0L)) return null
    return bundledChangelog(currentCode)
}

internal fun bundledChangelog(
    versionCode: Long,
    preferredLanguage: String? = null,
): List<ReleaseNoteBlock>? = when (versionCode) {
    109L, 110L -> listOf(
        ReleaseNoteBlock.Item("봇 연결 후 검색과 영상 목록 화면으로 바로 이동하도록 수정했어요."),
        ReleaseNoteBlock.Item("연결이 끊기거나 재연결 중이어도 기존에 받은 영상 목록을 볼 수 있어요."),
        ReleaseNoteBlock.Item("봇에서 저장한 오디오가 변환 탭의 추출 완료 화면에 나타나는 문제를 수정했어요."),
    )
    111L -> listOf(
        ReleaseNoteBlock.Heading("다운로드 알림 개선"),
        ReleaseNoteBlock.Item("다운로드 중인 오디오를 보관함 목록에서 확인할 수 있어요.", depth = 1),
        ReleaseNoteBlock.Item("진행률, 다운로드 속도, 예상 남은 시간을 보관함과 시스템 알림에 표시해요.", depth = 1),
        ReleaseNoteBlock.Item("보관함과 시스템 알림에서 다운로드를 중지할 수 있어요.", depth = 1),
        ReleaseNoteBlock.Item("다운로드가 완료되면 시스템 알림으로 알려줘요.", depth = 1),
        ReleaseNoteBlock.Heading("업데이트 안내 개선"),
        ReleaseNoteBlock.Item("언어에 맞는 변경사항을 목록으로 정리해 읽기 편하게 개선했어요.", depth = 1),
    )
    125L -> parseReleaseNotes(
        body = CHANGELOG_1_1_0,
        preferredLanguage = preferredLanguage,
        releaseTitle = "싴붕이 1.1.0",
        version = "1.1.0",
        releaseUrl = null,
    ).blocks
    132L -> parseReleaseNotes(
        body = CHANGELOG_1_1_1,
        preferredLanguage = preferredLanguage,
        releaseTitle = "싴붕이 1.1.1",
        version = "1.1.1",
        releaseUrl = null,
    ).blocks
    133L -> parseReleaseNotes(
        body = CHANGELOG_1_1_2,
        preferredLanguage = preferredLanguage,
        releaseTitle = "싴붕이 1.1.2",
        version = "1.1.2",
        releaseUrl = null,
    ).blocks
    137L -> parseReleaseNotes(
        body = CHANGELOG_1_1_3,
        preferredLanguage = preferredLanguage,
        releaseTitle = "싴붕이 1.1.3",
        version = "1.1.3",
        releaseUrl = null,
    ).blocks
    // The 1.1.4 builds share the final release notes.
    149L, 150L, 151L, 152L, 153L, 154L, 155L -> parseReleaseNotes(
        body = CHANGELOG_1_1_4,
        preferredLanguage = preferredLanguage,
        releaseTitle = "싴붕이 1.1.4",
        version = "1.1.4",
        releaseUrl = null,
    ).blocks
    161L -> parseReleaseNotes(
        body = CHANGELOG_1_2_0A,
        preferredLanguage = preferredLanguage,
        releaseTitle = "싴붕이 1.2.0a",
        version = "1.2.0a",
        releaseUrl = null,
    ).blocks
    163L, 164L -> {
        val version = if (versionCode == 163L) "1.2.0a" else "1.2.1"
        parseReleaseNotes(
            body = if (versionCode == 164L) CHANGELOG_1_2_1 else CHANGELOG_1_2_UI,
            preferredLanguage = preferredLanguage,
            releaseTitle = "싴붕이 $version",
            version = version,
            releaseUrl = null,
        ).blocks
    }
    167L, 168L, 169L, 170L, 171L -> parseReleaseNotes(
        body = when (versionCode) {
            171L -> CHANGELOG_1_2_2_FINAL
            170L -> CHANGELOG_1_2_2_INBOX
            169L -> CHANGELOG_1_2_2_SCROLL
            else -> CHANGELOG_1_2_2
        },
        preferredLanguage = preferredLanguage,
        releaseTitle = "싴붕이 1.2.2",
        version = "1.2.2",
        releaseUrl = null,
    ).blocks
    else -> null
}

private val CHANGELOG_1_2_2 = """
    ## 한국어

    ### 썸네일 오류 개선

    - 일부 영상의 썸네일이 정상적으로 표시되지 않는 문제를 개선했어요.
    - 썸네일이 없는 영상은 재생하거나 저장할 때 영상에서 직접 썸네일을 생성해요.

    ## English

    ### Thumbnail improvements

    - Improved thumbnail loading for videos whose thumbnails were not displaying correctly.
    - Thumbnails are now generated directly from videos during playback or saving when no thumbnail is available.
""".trimIndent()

private val CHANGELOG_1_2_2_SCROLL = CHANGELOG_1_2_2
    .replace("## English", "### 버그 수정\n\n- 앱을 새로 실행하면 봇 목록이 중간부터 표시되던 문제를 수정했어요.\n\n## English") +
    "\n\n### Bug fixes\n\n- Fixed an issue where the bot inbox opened partway down the list when you launched the app."

private val CHANGELOG_1_2_2_INBOX = CHANGELOG_1_2_2_SCROLL
    .replace("\n\n## English", "\n- 봇 목록 맨 위에서 새 영상을 받으면 위로 스크롤하지 않아도 바로 볼 수 있어요. 아래로 스크롤한 상태에서는 보던 위치를 유지해요.\n\n## English") +
    "\n- New videos now appear immediately when you’re at the top of the bot inbox. If you’ve scrolled down, your place is preserved."

private val CHANGELOG_1_2_2_FINAL = CHANGELOG_1_2_2
    .replace("## English", "### 버그 수정\n\n- 봇 목록에서 발생하던 스크롤 관련 오류를 수정했어요.\n\n## English") +
    "\n\n### Bug fixes\n\n- Fixed scrolling issues in the bot inbox."

private val CHANGELOG_1_2_0A = """
    # 싴붕이 1.2.0a

    ## 한국어

    ### 보안

    - 보안을 개선했어요.

    ## English

    ### Security

    - Improved security.
""".trimIndent()

private val CHANGELOG_1_2_UI = """
    ## 한국어

    ### 봇과 보관함

    - 검색창과 태그·정렬·보기 옵션 사이를 좁혀 한눈에 보기 쉽게 정리했어요.
    - 목록과 그리드에서 재생 시간과 태그를 제목 아래에 모아 보여줘요.

    ### 오디오 추출

    - 영상이 없을 때는 영상 선택을, 추출 중에는 진행 상태와 취소 버튼을 먼저 보여줘요.
    - 추출이 끝나면 결과 파일의 크기를 확인할 수 있어요. 같은 화면에서 **보관함에서 보기**를 누르거나 **다시 추출**할 수 있어요.

    ### 플레이어와 재생 대기열

    - 플레이어 상단에서 재생을 시작한 곳을 확인할 수 있어요. 재생목록이면 목록 이름을, 봇이나 보관함에서 직접 재생하면 등록된 태그를 보여줘요.
    - 플레이어의 **더보기**에서 현재 항목을 재생 대기열이나 재생목록에 추가하고, 대기열에서 현재 항목 하나만 뺄 수 있어요.
    - 플레이어 하단의 재생 대기열 버튼 옆에서 **다른 앱으로 재생**을 바로 열 수 있어요.
    - 재생 대기열의 상단 막대를 끌어 올리거나 목록을 위로 밀어 더 크게 펼칠 수 있어요. 각 항목 오른쪽 손잡이를 끌어 순서를 바꿀 수 있어요.
    - 대기열 제목 아래에 항목 수를 표시하고, 현재 항목 아래에 **재생 중**이나 **일시정지됨**을 표시해요.
    - 재생 위치를 옮긴 직후 다시 불러와야 할 때, 선택한 위치에서 이어지도록 개선했어요.

    ### 설정과 오픈소스 라이선스

    - 설정에서 **자동 업데이트 확인**의 제목이나 설명을 눌러도 켜고 끌 수 있어요.
    - 오픈소스 라이선스 목록을 앱에 포함된 라이브러리, 앱 자체 라이선스, 기기에서 제공하는 구성으로 나눴어요. 라이브러리 이름이나 구성 요소를 검색할 수 있어요.
    - 라이브러리 상세에서 버전과 소스를 확인하고, 별도 화면에서 라이선스 원문을 읽거나 필요한 부분을 복사할 수 있어요.

    ### 보안 개선

    - 보안을 개선했어요.

    ## English

    ### Bot and Library

    - Moved the search field closer to the tag, sort, and view options so they’re easier to scan together.
    - Grouped duration and tags under the title in list and grid cards.

    ### Audio extraction

    - The screen now leads with video selection before you choose a file, and with progress and cancellation during extraction.
    - After extraction, check the output file size, choose **View in Library**, or **Extract again** from the same screen.

    ### Player and playback queue

    - The top of the player shows where playback started. It shows the playlist name for playlist playback and any tags for items played directly from the Bot or Library.
    - Use the player’s **More** menu to add the current item to the queue or a playlist, or remove just the current queue entry.
    - Open **Play in another app** next to the queue button at the bottom of the player.
    - Expand the playback queue by pulling its top handle up or scrolling the list upward. Drag the handle on the right of an item to reorder it.
    - See the item count under the queue title and the **Playing** or **Paused** state under the current item.
    - If playback needs to reload just after you seek, it now resumes from the position you selected.

    ### Settings and open-source licenses

    - Tap the title or description of **Check for updates automatically** to toggle the setting.
    - Find separate sections for bundled libraries, the app’s own license, and components provided by your device. Search by library or component name.
    - Check a library’s version and source, then open the full license in a dedicated view to read it or copy a selection.

    ### Security improvements

    - Improved security.
""".trimIndent()

private val CHANGELOG_1_2_1 = CHANGELOG_1_2_UI
    .replace("## 한국어\n\n", "## 한국어\n\n### Telegram 호환성\n\n- Rich Message 지원\n\n")
    .replace("## English\n\n", "## English\n\n### Telegram compatibility\n\n- Rich Message support\n\n")

// Approved bilingual release notes. Keep category order and wording unchanged.
private val CHANGELOG_1_1_0 = """
    # 싴붕이 1.1.0

    ## 한국어

    ### 다운로드 기능 개선

    - 봇 영상을 저장하는 동안에도 다른 영상의 저장 버튼을 사용할 수 있어요.
    - 설정에서 저장 방식을 선택할 수 있어요. `차례로 저장`은 저장 버튼을 누른 순서대로 한 건씩, `동시에 저장`은 최대 3건을 함께 다운로드해요.
    - 보관함과 시스템 알림에서 다운로드를 일시 중지하고 다시 진행할 수 있어요.
    - 차례로 저장할 때 일시 중지한 항목은 건너뛰고 다음 항목을 진행해요. 재개한 항목은 원래 요청 순서로 돌아가며, 진행 중인 다운로드는 유지해요.
    - 중복된 진행 요약 알림을 정리하고, 저장이 완료되면 완료된 파일 이름으로 알려줘요.
    - 다운로드 취소 후 진행 알림이 남거나 다시 나타나던 문제를 수정했어요.

    ### 태그와 검색

    - 보관함의 오디오와 봇 영상에 태그를 추가하고 편집할 수 있어요.
    - 검색창에서 제목과 태그를 함께 검색하고, `#태그`로 태그만 검색할 수 있어요.
    - 태그 필터로 원하는 항목을 모아 볼 수 있어요.

    ### 테마

    - 설정에서 라이트 모드, 다크 모드, 시스템 설정 따르기를 선택할 수 있어요.

    ### 첫 사용 가이드

    - 처음 설치했을 때 앱 설정과 봇 연결을 안내하는 환영 가이드를 추가했어요.
    - 봇 연결도 가이드 안에서 진행할 수 있고, 나중에 설정할 수도 있어요.

    ### 오픈소스 라이선스

    - 설정에 오픈소스 라이선스 목록과 상세 화면을 추가했어요.
    - 사용한 라이브러리의 버전, 용도, 저작권 고지와 라이선스 원문을 확인할 수 있어요. 원문은 오프라인에서도 읽고 복사할 수 있어요.

    ### 버그 수정

    - 봇 연결이 끊겼을 때 새로고침으로 다시 연결을 시도하도록 수정했어요.
    - 다운로드 시작 안내가 준비 상태 전환 직후 사라지던 문제를 수정했어요.

    ## English

    ### Download improvements

    - You can save other bot videos while a save is already in progress.
    - Choose a save mode in Settings. Sequential mode downloads one item at a time in the order you tap Save; parallel mode downloads up to three items together.
    - Pause and resume downloads from the Library or system notifications.
    - Sequential mode skips paused items and continues with the next download. Resumed items return to their original queue order without interrupting an active download.
    - Removed the redundant progress summary notification. Successful saves now show a completion notification with the saved file's name.
    - Fixed progress notifications remaining or reappearing after a download was cancelled.

    ### Tags and search

    - Add and edit tags for Library audio and bot videos.
    - Search titles and tags together, or use `#tag` to search tags only.
    - Use tag filters to find the items you want.

    ### Themes

    - Choose light mode, dark mode, or follow the system theme in Settings.

    ### First-use guide

    - A new welcome guide helps you configure the app and connect your bot after a fresh installation.
    - Connect your bot within the guide, or choose to set it up later.

    ### Open-source licenses

    - Added an open-source license list and detail pages in Settings.
    - View library versions, descriptions, copyright notices, and original license texts. License texts are available offline and can be copied.

    ### Bug fixes

    - Refresh now retries the bot connection when disconnected.
    - Fixed the download-start message disappearing immediately after preparation finished.
""".trimIndent()

// Approved bilingual release notes. Keep category order and wording unchanged.
private val CHANGELOG_1_1_1 = """
    # 싴붕이 1.1.1

    ## 한국어

    ### 재생 기능 개선
    - Android 미디어 컨트롤에 이전·다음 항목과 10초 앞뒤 이동 버튼을 추가했어요.

    ### 제목 편집 개선
    - 영상 제목의 120자 제한을 제거했어요.
    - 긴 영상 제목을 편집할 때 입력란의 폭을 충분히 사용하고, 글자 단위로 줄바꿈되도록 개선했어요.

    ### 버그 수정
    - `재생`을 누르면 선택한 파일만 재생해야 하는데 기존 재생목록에 추가되던 문제를 수정했어요.
    - 재생 중인 항목을 재생목록에서 삭제해도 재생이 계속되던 문제를 수정했어요.
    - 재생이 끝난 뒤 재생목록의 다음 항목으로 이어지지 않던 문제를 수정했어요.
    - 긴 파일 이름과 검색어를 편집할 때 커서를 좌우 끝에 잡고 있어도 스크롤되지 않던 문제를 수정했어요.
    - 업데이트 다운로드 완료 알림을 눌러도 설치 화면이 열리지 않던 문제를 수정했어요.

    ## English

    ### Playback improvements
    - Added previous, next, and 10-second backward and forward controls to Android media controls.

    ### Title editing improvements
    - Removed the 120-character limit for video titles.
    - Long video titles now use the available input width and wrap at character boundaries while editing.

    ### Bug fixes
    - Fixed `Play` appending the selected file to the existing queue instead of replacing it.
    - Fixed playback continuing after the currently playing item was removed from the queue.
    - Fixed playback stopping instead of continuing to the next item in the queue.
    - Fixed long filenames and search queries not scrolling while holding the cursor handle at either edge.
    - Fixed the installer not opening when tapping the update download completion notification.
""".trimIndent()

// Approved bilingual release notes. Keep category order and wording unchanged.
private val CHANGELOG_1_1_2 = """
    # 싴붕이 1.1.2

    ## 한국어

    ### 검색 개선

    - 한글 초성으로 봇 영상과 보관함의 오디오를 검색할 수 있어요.
    - 초성과 일반 글자를 함께 입력했을 때도 검색할 수 있도록 개선했어요.

    ### 보안 설정

    - 기기에 등록된 지문·얼굴·PIN·패턴·비밀번호로 앱을 잠글 수 있어요.
    - 설정에 보안 항목을 추가하고, 앱 잠금 안내 화면을 개선했어요.
    - 보안 설정에서 시스템 미디어 컨트롤의 썸네일 표시를 켜거나 끌 수 있어요.

    ### 재생 기능 개선

    - 전체 플레이어에서 썸네일을 좌우로 밀어 이전·다음 곡으로 이동할 수 있어요. 옆 곡의 썸네일도 함께 움직여요.

    ### 다운로드 안정성 개선

    - 다운로드 입력이 불완전하게 끊기면 한 번 자동으로 다시 연결해 저장을 시도해요.
    - 아직 받지 못한 파일 끝부분을 다운로드 완료로 처리하지 않도록 개선했어요.

    ### 버그 수정

    - 빈 재생목록에 첫 항목을 추가해도 미니 플레이어가 표시되지 않던 문제를 수정했어요. 이제 정지 상태의 미니 플레이어를 표시해요.
    - 스트리밍 곡을 전환할 때 플레이어가 순간적으로 사라졌다 다시 나타나던 문제를 수정했어요.
    - 좁은 화면에서 플레이어 버튼 배치로 앱이 종료되던 문제를 수정했어요.
    - 전체 플레이어가 상단 제목과 부제목을 가리지 않던 문제를 수정했어요.
    - 설정 화면이 전체 플레이어 뒤에 표시되던 문제를 수정했어요.

    ### 오픈소스 라이선스

    - es-hangul과 AndroidX Media3의 라이선스 안내를 추가했어요.

    ## English

    ### Search improvements

    - Search bot videos and Library audio using Korean initial consonants.
    - Improved searches that mix Korean initial consonants with regular characters.

    ### Security settings

    - Lock the app using the fingerprint, face, PIN, pattern, or password registered on your device.
    - Added a Security section in Settings and improved the app lock screen.
    - Turn thumbnail display in system media controls on or off in Security settings.

    ### Playback improvements

    - Swipe the artwork left or right in the expanded player to move to the previous or next track. The adjacent track's artwork moves with the gesture.

    ### Download reliability improvements

    - Saves automatically reconnect and retry once if the download input is interrupted before completion.
    - Improved handling of missing file-tail data so it is not treated as a completed download.

    ### Bug fixes

    - Fixed the mini player not appearing when adding the first item to an empty queue. It now appears without starting playback.
    - Fixed the player briefly disappearing and reappearing when switching streaming tracks.
    - Fixed a playback button layout issue that could close the app in narrow windows.
    - Fixed the expanded player leaving the app bar title and subtitle visible.
    - Fixed Settings appearing behind the expanded player.

    ### Open-source licenses

    - Added license notices for es-hangul and AndroidX Media3.
""".trimIndent()

// Approved bilingual release notes. Keep category order and wording unchanged.
private val CHANGELOG_1_1_3 = """
    # 싴붕이 1.1.3

    ## 한국어

    ### 버그 수정

    - 플레이어를 닫은 뒤 같은 항목을 추가하면 `이미 재생목록에 있어요`가 표시되던 문제를 수정했어요. 닫을 때 재생목록과 재개 상태도 초기화해요.
    - 봇과 보관함의 이름 수정 입력창이 서로 다르던 문제를 수정했어요. 보관함과 같은 한 줄 입력·가로 스크롤 방식으로 통일했어요.

    ## English

    ### Bug fixes

    - Fixed “Already in the queue” appearing when adding the same item after dismissing the player. Dismissing the player now also resets the queue and resume state.
    - Unified the Bot and Library rename fields to use the Library’s single-line input and horizontal scrolling.
""".trimIndent()

// Approved bilingual release notes. Keep category order and wording unchanged.
// The source-notice header stays outside this body: the parser only reads ## 한국어 / ## English.
private val CHANGELOG_1_1_4 = """
    ## 한국어

    ### 버그 수정

    - 최근 앱 화면에서 돌아온 뒤 잠금 해제 인증이 시작되지 않거나 재시도할 수 없던 문제를 수정했어요.

    ### 재생목록과 이어듣기

    - 일시정지한 뒤 앱을 다시 열면 재생목록과 저장 위치를 자동 재생 없이 미니 플레이어로 복원해요.
    - 봇·보관함 목록에서 듣던 항목을 다시 선택하면, 이어서 재생하거나 처음부터 재생할 수 있어요.
    - 플레이어와 재생목록에서 직접 재생할 때는 별도 질문 없이 저장된 위치부터 이어 들을 수 있어요.

    ### 플레이어와 안내

    - 미니·전체 플레이어에 재생 중 움직이고 일시정지하면 부드럽게 평평해지는 물결형 진행선을 적용했어요.
    - 펼쳐진 플레이어에서 다른 탭으로 이동하면 미니 플레이어로 접히도록 변경했어요.
    - 일회성 안내와 오류 메시지를 Android 시스템 토스트로 표시하도록 변경했어요.

    ### 라이브러리와 라이선스

    - 사용 라이브러리와 빌드 도구를 갱신하고, 라이선스와 대응 소스 안내를 업데이트했어요.

    ## English

    ### Bug fixes

    - Fixed an issue where unlocking authentication would not start or could not be retried after returning from the recent apps screen.

    ### Queue and resume playback

    - After pausing, reopening the app restores the queue and saved position in the mini player without starting playback automatically.
    - Selecting an unfinished item in the Bot or Library list lets you resume or start over.
    - Playing directly from the player or queue resumes from the saved position without an additional prompt.

    ### Player and feedback

    - Added a shared wavy progress indicator to the mini and expanded players. It moves during playback and smoothly flattens when paused.
    - Switching to another tab now collapses the expanded player.
    - Transient notices and errors now appear as Android system toasts.

    ### Libraries and licensing

    - Updated libraries, build tools, license information, and corresponding-source notices.
""".trimIndent()
