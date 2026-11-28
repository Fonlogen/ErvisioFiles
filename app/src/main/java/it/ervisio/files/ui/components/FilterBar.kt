package it.ervisio.files.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import it.ervisio.files.R
import it.ervisio.files.data.SortBy
import it.ervisio.files.domain.DateFilter
import it.ervisio.files.domain.FileFilter
import it.ervisio.files.domain.SizeFilter
import it.ervisio.files.domain.TypeFilter

fun SortBy.labelRes() = when (this) {
    SortBy.NAME -> R.string.sort_name
    SortBy.DATE -> R.string.sort_modified
    SortBy.SIZE -> R.string.sort_size
    SortBy.TYPE -> R.string.sort_type
}

fun TypeFilter.labelRes() = when (this) {
    TypeFilter.ALL -> R.string.filter_type_all
    TypeFilter.FOLDERS -> R.string.filter_type_folders
    TypeFilter.IMAGES -> R.string.cat_images
    TypeFilter.VIDEOS -> R.string.cat_videos
    TypeFilter.AUDIO -> R.string.cat_audio
    TypeFilter.DOCUMENTS -> R.string.cat_documents
    TypeFilter.ARCHIVES -> R.string.filter_type_archives
    TypeFilter.APKS -> R.string.filter_type_apks
    TypeFilter.OTHER -> R.string.filter_type_other
}

fun DateFilter.labelRes() = when (this) {
    DateFilter.ANY -> R.string.filter_date_any
    DateFilter.TODAY -> R.string.filter_date_today
    DateFilter.WEEK -> R.string.filter_date_week
    DateFilter.MONTH -> R.string.filter_date_month
    DateFilter.YEAR -> R.string.filter_date_year
    DateFilter.OLDER_THAN_YEAR -> R.string.filter_date_older
}

fun SizeFilter.labelRes() = when (this) {
    SizeFilter.ANY -> R.string.filter_size_any
    SizeFilter.SMALL -> R.string.filter_size_small
    SizeFilter.MEDIUM -> R.string.filter_size_medium
    SizeFilter.LARGE -> R.string.filter_size_large
    SizeFilter.HUGE -> R.string.filter_size_huge
}

/**
 * Horizontal row of chips: "Sort by", type, last-modified date and size filters, plus a reset chip.
 * The name filter is edited elsewhere (search field) and shown here as a removable chip.
 */
@Composable
fun FilterBar(
    sortBy: SortBy,
    ascending: Boolean,
    onSort: (SortBy, Boolean) -> Unit,
    filter: FileFilter,
    onFilter: (FileFilter) -> Unit,
    modifier: Modifier = Modifier,
    types: List<TypeFilter> = TypeFilter.entries,
    showSort: Boolean = true,
    showDateSize: Boolean = true,
) {
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showSort) {
            var open by remember { mutableStateOf(false) }
            Box {
                FilterChip(
                    selected = true, onClick = { open = true },
                    label = { Text(stringResource(sortBy.labelRes())) },
                    leadingIcon = { Icon(if (ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, stringResource(if (ascending) R.string.sort_ascending else R.string.sort_descending), Modifier.size(16.dp)) },
                )
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    SortBy.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(stringResource(s.labelRes())) },
                            trailingIcon = { if (s == sortBy) Icon(Icons.Filled.Check, null) },
                            onClick = { open = false; onSort(s, if (s == sortBy) ascending else s == SortBy.NAME || s == SortBy.TYPE) },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(stringResource(R.string.sort_ascending)) }, trailingIcon = { if (ascending) Icon(Icons.Filled.Check, null) }, onClick = { open = false; onSort(sortBy, true) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.sort_descending)) }, trailingIcon = { if (!ascending) Icon(Icons.Filled.Check, null) }, onClick = { open = false; onSort(sortBy, false) })
                }
            }
        }
        if (types.size > 1) MenuChip(
            label = if (filter.type == TypeFilter.ALL) stringResource(R.string.filter_type) else stringResource(filter.type.labelRes()),
            selected = filter.type != TypeFilter.ALL,
            options = types, current = filter.type, labelOf = { it.labelRes() },
        ) { onFilter(filter.copy(type = it)) }
        if (showDateSize) MenuChip(
            label = if (filter.date == DateFilter.ANY) stringResource(R.string.filter_date) else stringResource(filter.date.labelRes()),
            selected = filter.date != DateFilter.ANY,
            options = DateFilter.entries, current = filter.date, labelOf = { it.labelRes() },
        ) { onFilter(filter.copy(date = it)) }
        if (showDateSize) MenuChip(
            label = if (filter.size == SizeFilter.ANY) stringResource(R.string.filter_size) else stringResource(filter.size.labelRes()),
            selected = filter.size != SizeFilter.ANY,
            options = SizeFilter.entries, current = filter.size, labelOf = { it.labelRes() },
        ) { onFilter(filter.copy(size = it)) }
        if (filter.text.isNotBlank()) InputChip(
            selected = true, onClick = { onFilter(filter.copy(text = "")) },
            label = { Text("“${filter.text}”") },
            trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.clear), Modifier.size(16.dp)) },
        )
        if (filter.isActive) FilterChip(
            selected = false, onClick = { onFilter(FileFilter()) },
            label = { Text(stringResource(R.string.filter_reset)) },
        )
    }
}

@Composable
private fun <T> MenuChip(label: String, selected: Boolean, options: List<T>, current: T, labelOf: (T) -> Int, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected, onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(18.dp)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(
                    text = { Text(stringResource(labelOf(o))) },
                    trailingIcon = { if (o == current) Icon(Icons.Filled.Check, null) },
                    onClick = { open = false; onSelect(o) },
                )
            }
        }
    }
}
