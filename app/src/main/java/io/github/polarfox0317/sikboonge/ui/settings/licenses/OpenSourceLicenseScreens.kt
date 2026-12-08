package io.github.polarfox0317.sikboonge.ui.settings.licenses

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.polarfox0317.sikboonge.R
import io.github.polarfox0317.sikboonge.ui.components.CenteredLoading
import io.github.polarfox0317.sikboonge.ui.components.EdgeHoldSearchInputField
import io.github.polarfox0317.sikboonge.ui.shell.LocalUpdateController
import io.github.polarfox0317.sikboonge.ui.theme.AppDimens
import io.github.polarfox0317.sikboonge.ui.theme.rememberWindowTier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val LICENSES_INTRO =
    "싴붕이는 다음 오픈소스 소프트웨어를 사용해요. 각 항목에서 저작권 고지와 라이선스 원문을 확인할 수 있어요."
private val paddedLicenseLine = Regex("""(?m)^[ \t]+[^\r\n]+""")
// These centered titles and credits use spaces as layout in the bundled text files.
private val licenseDisplayHeadings = setOf(
    "Apache License",
    "Version 2.0, January 2004",
    "http://www.apache.org/licenses/",
    "https://www.apache.org/licenses/",
    "GNU GENERAL PUBLIC LICENSE",
    "GNU LESSER GENERAL PUBLIC LICENSE",
    "GNU LIBRARY GENERAL PUBLIC LICENSE",
    "Version 2, June 1991",
    "Version 2.1, February 1999",
    "Version 3, 29 June 2007",
    "Preamble",
    "TERMS AND CONDITIONS",
    "TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION",
    "NO WARRANTY",
    "END OF TERMS AND CONDITIONS",
    "How to Apply These Terms to Your New Programs",
    "How to Apply These Terms to Your New Libraries",
    "Jean-Marc Valin, Timothy B. Terriberry,",
    "CSIRO, Gregory Maxwell, Mark Borgerding,",
    "Erik de Castro Lopo",
    "Organisation (CSIRO)",
)

internal fun licenseReaderText(source: String): String = paddedLicenseLine.replace(source) { match ->
    val aligned = match.value.trimStart(' ', '\t')
    if (aligned.trimEnd() in licenseDisplayHeadings ||
        aligned.startsWith("59 Temple Place,") || aligned.startsWith("51 Franklin ")
    ) aligned else match.value
}

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
internal fun OpenSourceLicenseListScreen(
    searchVisible: Boolean,
    requestSearchFocus: Boolean,
    onSearchFocusHandled: () -> Unit,
    onOpenLicense: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val horizontalPadding = AppDimens.contentHorizontalPadding(rememberWindowTier())
    val currentAppVersion = LocalUpdateController.current.currentVersionName
    val listState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val search = rememberTextFieldState()
    val searchBarState = rememberSearchBarState()
    val query = search.text.toString().trim()
    val searching = searchVisible && query.isNotEmpty()
    val sections = remember { OpenSourceLicenses.sections() }
    val results = remember(query, searching) { if (searching) OpenSourceLicenses.search(query) else emptyList() }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var previousQuery by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(searchVisible, requestSearchFocus) {
        if (!searchVisible) search.clearText()
        if (searchVisible && requestSearchFocus) {
            focus.requestFocus()
            keyboard?.show()
            onSearchFocusHandled()
        }
    }
    LaunchedEffect(query) {
        if (query != previousQuery) {
            searchListState.scrollToItem(0)
            previousQuery = query
        }
    }

    Box(modifier.fillMaxSize().padding(contentPadding).consumeWindowInsets(contentPadding), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = AppDimens.maxFormWidth).fillMaxSize().padding(horizontal = horizontalPadding)) {
            if (searchVisible) {
                SearchBar(
                    state = searchBarState,
                    inputField = {
                        EdgeHoldSearchInputField(
                            state = search,
                            onSearch = { keyboard?.hide() },
                            placeholder = { Text("라이브러리 및 구성 요소 검색") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                            trailingIcon = if (search.text.isNotEmpty()) {
                                {
                                    IconButton(onClick = search::clearText) {
                                        Icon(painterResource(R.drawable.ic_close), contentDescription = "검색어 지우기")
                                    }
                                }
                            } else null,
                            modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("licenseSearchInput"),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("licenseList"),
                state = if (searching) searchListState else listState,
                contentPadding = PaddingValues(bottom = AppDimens.sectionSpacing),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                if (searching) {
                    if (results.isEmpty()) {
                        item(key = "no-license-results") { LicenseHeading("검색 결과가 없어요") }
                    }
                    itemsIndexed(results, key = { _, entry -> entry.id }) { index, entry ->
                        val parent = OpenSourceLicenses.parentOf(entry.id)
                        val caption = parent?.let { "${it.name}의 구성 요소\n" }.orEmpty()
                        LicenseEntryRow(entry, currentAppVersion, index, results.size, caption, onOpenLicense)
                    }
                } else {
                    item(key = "license-intro") {
                        Text(
                            LICENSES_INTRO,
                            modifier = Modifier.padding(top = AppDimens.itemSpacing),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    sections.forEach { section ->
                        item(key = "license-section-${section.id}") { LicenseHeading(section.title) }
                        itemsIndexed(section.entries, key = { _, entry -> entry.id }) { index, entry ->
                            LicenseEntryRow(entry, currentAppVersion, index, section.entries.size, "", onOpenLicense)
                        }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LicenseEntryRow(
    entry: OpenSourceLicense,
    currentAppVersion: String,
    index: Int,
    count: Int,
    captionPrefix: String,
    onOpenLicense: (String) -> Unit,
) {
    val version = if (entry.id == "sikboonge") currentAppVersion else entry.version
    LicenseRow(
        title = entry.name,
        supportingText = "$captionPrefix${entry.licenseLabel} · $version",
        index = index,
        count = count,
        onClick = { onOpenLicense(entry.id) },
        modifier = Modifier.testTag("license_${entry.id}"),
    )
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun OpenSourceLicenseDetailScreen(
    entry: OpenSourceLicense,
    onOpenDocument: (String) -> Unit,
    onOpenComponent: (String) -> Unit,
    onFeedback: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current
    val version = if (entry.id == "sikboonge") LocalUpdateController.current.currentVersionName else entry.version
    val horizontalPadding = AppDimens.contentHorizontalPadding(rememberWindowTier())
    val children = remember(entry.id) { OpenSourceLicenses.childrenOf(entry.id) }
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    val componentCount = entry.components.size + children.size
    val scrollState = rememberScrollState()

    Box(modifier.fillMaxSize().padding(contentPadding).consumeWindowInsets(contentPadding), Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = AppDimens.maxFormWidth).fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = horizontalPadding, vertical = AppDimens.itemSpacing)
                .testTag("licenseDetail"),
            verticalArrangement = Arrangement.spacedBy(AppDimens.sectionSpacing),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.listItemSpacing)) {
                Text("${entry.licenseLabel} · $version", style = MaterialTheme.typography.titleMedium)
                Text(entry.description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                LicenseHeading("라이선스 문서", compact = true)
                entry.documents.forEachIndexed { index, document ->
                    LicenseRow(
                        title = document.title,
                        index = index,
                        count = entry.documents.size,
                        onClick = { onOpenDocument(document.key) },
                        modifier = Modifier.testTag("licenseDocument_${document.key}"),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.listItemSpacing)) {
                LicenseHeading("저작권 고지", compact = true)
                SelectionContainer { Text(entry.copyrightNotice, style = MaterialTheme.typography.bodyMedium) }
            }
            if (entry.sources.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    LicenseHeading("소스", compact = true)
                    entry.sources.forEachIndexed { index, source ->
                        LicenseRow(
                            title = source.label,
                            index = index,
                            count = entry.sources.size,
                            onClick = {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.url)))
                                } catch (_: ActivityNotFoundException) {
                                    onFeedback("열 수 있는 브라우저가 없어요.", true)
                                } catch (_: SecurityException) {
                                    onFeedback("브라우저를 열 수 없어요.", true)
                                }
                            },
                            modifier = Modifier.testTag("licenseSource_$index"),
                            external = true,
                        )
                    }
                }
            }
            if (componentCount > 0) {
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.listItemSpacing)) {
                    LicenseRow(
                        title = "구성 요소 ${componentCount}개",
                        index = 0,
                        count = 1,
                        onClick = { expanded = !expanded },
                        modifier = Modifier.testTag("licenseComponents").semantics {
                            stateDescription = if (expanded) "펼쳐짐" else "접힘"
                        },
                        expansion = expanded,
                    )
                    if (expanded) {
                        if (children.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                                children.forEachIndexed { index, child ->
                                    LicenseEntryRow(child, version, index, children.size, "", onOpenComponent)
                                }
                            }
                        }
                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.listItemSpacing)) {
                                entry.components.forEach { component -> Text(component, style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun OpenSourceLicenseDocumentScreen(
    entry: OpenSourceLicense,
    document: LicenseDocument,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current
    val horizontalPadding = AppDimens.contentHorizontalPadding(rememberWindowTier())
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    var result by remember(entry.id, document.key, attempt) { mutableStateOf<Result<String>?>(null) }
    val scroll = rememberScrollState()

    LaunchedEffect(entry.id, document.key, attempt) {
        result = try {
            Result.success(withContext(Dispatchers.IO) { readLicenseDocument(context, document) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }
    val state = result
    Box(modifier.fillMaxSize().padding(contentPadding).consumeWindowInsets(contentPadding), Alignment.TopCenter) {
        when {
            state == null -> CenteredLoading(label = "불러오는 중", modifier = Modifier.align(Alignment.Center))
            state.isFailure -> Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = horizontalPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppDimens.listItemSpacing),
            ) {
                Text("라이선스 원문을 불러오지 못했어요.", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { attempt++ }, shapes = ButtonDefaults.shapes()) { Text("다시 시도") }
            }
            else -> Column(
                modifier = Modifier.widthIn(max = AppDimens.maxFormWidth).fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(horizontal = horizontalPadding, vertical = AppDimens.itemSpacing)
                    .testTag("licenseReader"),
                verticalArrangement = Arrangement.spacedBy(AppDimens.sectionSpacing),
            ) {
                Text(entry.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SelectionContainer {
                    val source = state.getOrThrow()
                    val text = remember(source) { licenseReaderText(source) }
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.testTag("licenseDocumentBody"),
                    )
                }
            }
        }
    }
}

@Composable
private fun LicenseHeading(title: String, compact: Boolean = false) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = if (compact) 0.dp else AppDimens.sectionSpacing, bottom = AppDimens.listItemSpacing)
            .semantics { heading() },
    )
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LicenseRow(
    title: String,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    external: Boolean = false,
    expansion: Boolean? = null,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier.fillMaxWidth(),
        content = { Text(title) },
        supportingContent = supportingText?.let { { Text(it) } },
        trailingContent = {
            val rotation = when (expansion) {
                true -> 180f
                false -> 0f
                null -> -90f
            }
            Icon(
                painter = painterResource(if (external) R.drawable.ic_media_external else R.drawable.ic_keyboard_arrow_down),
                contentDescription = if (external) "외부 브라우저에서 열기" else null,
                modifier = Modifier.size(24.dp).graphicsLayer(rotationZ = if (external) 0f else rotation),
            )
        },
    )
}

internal fun readLicenseDocument(context: Context, document: LicenseDocument): String = when {
    document.assetPath != null -> context.assets.open(document.assetPath).use { input ->
        input.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
    document.rawResourceName != null -> {
        val resourceId = context.resources.getIdentifier(document.rawResourceName, "raw", context.packageName)
        check(resourceId != 0) { "라이선스 원문 리소스를 찾을 수 없어요." }
        context.resources.openRawResource(resourceId).use { input ->
            input.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }
    else -> error("라이선스 원문 위치가 지정되지 않았어요.")
}
