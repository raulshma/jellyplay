package com.raulshma.jellyplay.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.groupedItemContainerColor
import com.raulshma.jellyplay.core.designsystem.theme.groupedShape
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.monoStyleOr
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryContainerContentColor
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.ui.components.SheetHeader
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.core.ui.components.matchesPickerQuery
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_confirm
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_picker_no_results
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_picker_search
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_save
import org.jetbrains.compose.resources.stringResource

/**
 * Lazy-list key for a null picker option — an identity sentinel no real option
 * value can equal. A String (not a bare `Any()`): a lazy item key flows into
 * `SaveableStateHolder.SaveableStateProvider`, which only accepts
 * Bundle-saveable types — an `Any()` sentinel throws
 * `IllegalArgumentException: Type of the key java.lang.Object@… is not
 * supported` on the row's first re-composition (scroll out and back, or a
 * filter round trip) — issue #213, the Audio/Subtitle Language pickers whose
 * option lists lead with a null "Default". The NUL prefix makes a collision
 * with a real option impossible (settings pickers key on enums, ints, ISO
 * language codes and plain labels — none can contain a control character).
 */
private const val NullOptionKey = "\u0000null-option"

/**
 * Prefix for an option's fallback lazy-row key. Some pickers key on a custom
 * option type (`StorageMount` for the download-location picker) that is not
 * Bundle-saveable, so the row keys on its index in the caller's list instead —
 * a plain Int/String is always accepted by `SaveableStateHolder`. The NUL
 * prefix keeps the fallback key from colliding with a real String option.
 */
private const val IndexedOptionKeyPrefix = "\u0000indexed-option-"

/**
 * One picker option paired with its index in the caller's ORIGINAL [items]
 * list. The index is the Bundle-safe lazy-row key fallback for custom option
 * types; pairing it here (rather than re-deriving it after search filtering)
 * keeps a row's key stable while the user filters the list.
 */
private data class IndexedPickerOption<out T>(val index: Int, val item: T) {

    /**
     * The lazy-row key fed to `SaveableStateHolder`: the option value itself
     * for Bundle-safe primitives/Strings/enums (preserving option identity
     * across filter edits), else the original-list index. Issue #224: keying a
     * `StorageMount` value directly crashed the app with
     * `Type of the key … is not supported`.
     */
    fun lazyRowKey(): Any = when (val value = item) {
        null -> NullOptionKey
        is String, is Int, is Long, is Short, is Byte, is Float, is Double,
        is Boolean, is Char, is Enum<*> -> value
        else -> "$IndexedOptionKeyPrefix$index"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsChipPickerSheet(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    // Horizontal chips stay legible only for short option sets; otherwise the
    // equal-weight row squeezes each chip and the text wraps vertically. Fall
    // back to the vertical list layout used by SettingsListPickerSheet when
    // there are too many options or any label is too long to fit on one line.
    val useVertical = options.size > MAX_HORIZONTAL_CHIPS ||
        options.any { it.length > MAX_HORIZONTAL_CHIP_LABEL_CHARS }

    // A long flat option list searches better than it chips: delegate to the
    // list picker (which owns the search mode) instead of rendering chips.
    if (options.size >= 10) {
        SettingsListPickerSheet(
            title = title,
            items = options.indices.toList(),
            label = { options[it] },
            isSelected = { it == selectedIndex },
            onDismiss = onDismiss,
            onSelect = onSelect,
        )
        return
    }

    TvSafeSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp),
        ) {
            SheetHeader(title = title)
            if (useVertical) {
                LazyColumn {
                    itemsIndexed(
                        options,
                        key = { _, label -> label },
                        contentType = { _, _ -> "option" },
                    ) { index, label ->
                        ChipOptionRow(
                            label = label,
                            selected = index == selectedIndex,
                            index = index,
                            count = options.size,
                            onClick = { onSelect(index); onDismiss() },
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEachIndexed { index, label ->
                        val isSelected = index == selectedIndex
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelect(index); onDismiss() },
                            label = {
                                Text(
                                    label,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = LocalThemeAppearance.current.shape(AppearanceShape.EXTRA_LARGE, ShapeCache.smoothPill),
                            // Selected ink measured against the container wash
                            // (primaryContainerContentColor): neither onSurface
                            // nor onPrimaryContainer wins in every scheme.
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = primaryContainerContentColor(),
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                borderColor = Color.Transparent,
                                // The border follows the measured ink, never
                                // the paired container ink the label rejects.
                                selectedBorderColor = primaryContainerContentColor(),
                                enabled = true,
                                selected = isSelected,
                            ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Max options rendered as horizontal chips before falling back to a vertical list.
 * Beyond this the equal-weight row squeezes each chip and labels wrap vertically.
 */
private const val MAX_HORIZONTAL_CHIPS = 4

/**
 * Max characters per chip label for the horizontal layout. Longer labels (e.g.
 * "Track Normalization") overflow a single line and get squished.
 */
private const val MAX_HORIZONTAL_CHIP_LABEL_CHARS = 8

/**
 * A single vertical option row matching [SettingsListPickerSheet]'s styling, so
 * the horizontal chip fallback reads as the same picker rather than a different
 * component.
 */
@Composable
private fun ChipOptionRow(
    label: String,
    selected: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit,
) {
    val appearance = LocalThemeAppearance.current
    // One grouped list: outer corners only on the first/last row (all four
    // on a lone row), square joins between — never a rounded middle row.
    val shape = appearance.groupedShape(index, count, innerRadius = 0.dp)
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .semantics {
                this.selected = selected
                role = Role.RadioButton
            }
            .tvFocusIndicator(tvFocusState, shape)
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else groupedItemContainerColor(),
            )
            .then(tvFocusState.focusModifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) primaryContainerContentColor() else MaterialTheme.colorScheme.onSurface,
        )
        if (selected) {
            Icon(
                Tabler.Outline.Check,
                contentDescription = null,
                tint = primaryContainerContentColor(),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> SettingsListPickerSheet(
    title: String,
    items: List<T>,
    label: (T) -> String,
    subtitle: (T) -> String = { "" },
    leadingColor: (T) -> androidx.compose.ui.graphics.Color? = { null },
    isSelected: (T) -> Boolean,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    var searching by rememberSaveable(title) { mutableStateOf(false) }
    var query by rememberSaveable(title) { mutableStateOf("") }
    val searchLabel = stringResource(Res.string.settings_picker_search)
    // Pair each option with its original index once, before search filtering:
    // the lazy-row key falls back to that index for non-Bundle-saveable option
    // types (see IndexedPickerOption.lazyRowKey), and it must not shift with
    // the filtered list.
    val indexedItems = remember(items) {
        items.mapIndexed { index, item -> IndexedPickerOption(index, item) }
    }
    // The match runs per option (label + subtitle + toString); remembered off
    // the query so recompositions that don't change it skip the re-filter.
    val visibleItems = remember(indexedItems, query) {
        indexedItems.filter {
            matchesPickerQuery(query, label(it.item), subtitle(it.item), it.item.toString())
        }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusManager = LocalFocusManager.current
    TvSafeSheet(onDismissRequest = onDismiss, sheetState = sheetState, showDragHandle = !searching) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (searching) 8.dp else 32.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (searching) {
                    IconButton(onClick = {
                        focusManager.clearFocus()
                        searching = false
                        query = ""
                    }) {
                        Icon(Tabler.Outline.ArrowLeft, contentDescription = title)
                    }
                    PickerSearchField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = searchLabel,
                        requestFocus = true,
                        modifier = Modifier.weight(1f).padding(end = 16.dp, top = 8.dp, bottom = 8.dp),
                    )
                } else {
                    Box(Modifier.weight(1f)) { SheetHeader(title = title) }
                }
                if (!searching && items.size >= 10) {
                    IconButton(onClick = { searching = !searching; query = "" }) {
                        Icon(Tabler.Outline.Search, contentDescription = searchLabel)
                    }
                }
            }
            if (visibleItems.isEmpty()) {
                Text(stringResource(Res.string.settings_picker_no_results), modifier = Modifier.padding(24.dp))
            }
            LazyColumn(modifier = Modifier.weight(1f, fill = false).tvFocusGroupRestorer()) {
                // Row key = the option value itself for Bundle-safe values, so
                // an option's identity survives filter edits instead of
                // shifting with its index; custom option types key on their
                // original-list index (see IndexedPickerOption.lazyRowKey).
                itemsIndexed(
                    visibleItems,
                    key = { _, option -> option.lazyRowKey() },
                    contentType = { _, _ -> "option" },
                ) { index, option ->
                    val item = option.item
                    val selected = isSelected(item)
                    val appearance = LocalThemeAppearance.current
                    val shape = appearance.groupedShape(index, visibleItems.size, innerRadius = 0.dp)

                    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp)
                            .semantics {
                                this.selected = selected
                                role = Role.RadioButton
                            }
                            .tvFocusIndicator(tvFocusState, shape)
                            .clip(shape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer
                                else groupedItemContainerColor(),
                            )
                            .then(tvFocusState.focusModifier)
                            .clickable {
                                onSelect(item)
                                onDismiss()
                            }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        leadingColor(item)?.let { dotColor ->
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    // Hairline ring so pale preview dots (e.g. a
                                    // pastel seed on a light sheet) stay visible.
                                    .border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
                                    .background(dotColor),
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                label(item),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (selected) primaryContainerContentColor() else MaterialTheme.colorScheme.onSurface,
                            )
                            subtitle(item).takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (selected) {
                            Icon(
                                Tabler.Outline.Check,
                                contentDescription = null,
                                tint = primaryContainerContentColor(),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Shared compact search input; focusing it also keeps it above a changing IME. */
@Composable
internal fun PickerSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    requestFocus: Boolean = false,
    onFocusChange: (Boolean) -> Unit = {},
) {
    val focusRequester = remember { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    var focused by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        modifier = modifier
            .testTag("settings-picker-search")
            .focusRequester(focusRequester)
            .bringIntoViewRequester(bringIntoViewRequester)
            .onFocusChanged {
                focused = it.isFocused
                onFocusChange(it.isFocused)
            },
        colors = houseTextFieldColors(),
    )
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            withFrameNanos { }
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(focused, imeBottom) {
        if (focused) {
            withFrameNanos { }
            bringIntoViewRequester.bringIntoView()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSliderSheet(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: (Float) -> String,
    rangeStartLabel: String,
    rangeEndLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    var sliderValue by remember(value) { mutableStateOf(value) }

    TvSafeSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            SheetHeader(title = title)
            Text(
                valueLabel(sliderValue),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(16.dp))
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                valueRange = valueRange,
                steps = steps,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    rangeStartLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    rangeEndLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
            androidx.compose.material3.Button(
                colors = primaryButtonColors(),
                onClick = { onConfirm(sliderValue) },
                modifier = Modifier.fillMaxWidth(),
                shape = LocalThemeAppearance.current.shape(AppearanceShape.EXTRA_LARGE, ShapeCache.smoothPill),
            ) {
                Text(stringResource(Res.string.settings_confirm))
            }
        }
    }
}

// Note: the TV-vs-Mobile sheet branch lives canonically in
// `core/ui/.../components/TvSafeSheet.kt`; callers invoke `TvSafeSheet`
// directly.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsTextPickerSheet(
    title: String,
    initialText: String,
    helperText: String,
    placeholder: String = "",
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember(initialText) { mutableStateOf(initialText) }

    // A text-input sheet must open fully expanded: a partially-expanded sheet
    // cannot grow when the IME appears, so the keyboard would just cover the
    // field. TvSafeSheet's imePadding lifts content only in the expanded state.
    val textSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    TvSafeSheet(
        onDismissRequest = onDismiss,
        sheetState = textSheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            SheetHeader(title = title)
            if (helperText.isNotEmpty()) {
                Text(
                    helperText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
            }
            androidx.compose.material3.OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier
                    .fillMaxWidth()
                    // fill=false keeps the field wrap-height, but lets it
                    // compress when the open IME leaves the sheet short on
                    // room instead of pushing the save button under it.
                    .weight(1f, fill = false)
                    .heightIn(min = 200.dp),
                textStyle = LocalThemeAppearance.current.monoStyleOr(
                    MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    ),
                ),
                placeholder = if (placeholder.isNotEmpty()) {
                    @Composable {
                        Text(
                            placeholder,
                            style = LocalThemeAppearance.current.monoStyleOr(
                                MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                ),
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    null
                },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    autoCorrectEnabled = false,
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None,
                ),
                colors = houseTextFieldColors(),
            )
            Spacer(Modifier.height(20.dp))
            androidx.compose.material3.Button(
                colors = primaryButtonColors(),
                onClick = { onSave(text) },
                modifier = Modifier.fillMaxWidth(),
                shape = LocalThemeAppearance.current.shape(AppearanceShape.EXTRA_LARGE, ShapeCache.smoothPill),
            ) {
                Text(stringResource(Res.string.settings_save))
            }
        }
    }
}
