package com.techvisiondz.techyshare.presentation.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.techvisiondz.techyshare.R
import com.techvisiondz.techyshare.presentation.send.FileCategory

@Composable
fun FileCategoryChip(
    category: FileCategory,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val titleRes = when (category) {
        FileCategory.ALL -> R.string.category_all
        FileCategory.IMAGES -> R.string.category_images
        FileCategory.VIDEOS -> R.string.category_videos
        FileCategory.AUDIO -> R.string.category_audio
        FileCategory.DOCUMENTS -> R.string.category_documents
        FileCategory.APKS -> R.string.category_apks
    }

    FilterChip(
        selected = isSelected,
        onClick = onSelect,
        label = { Text(text = stringResource(titleRes)) },
        modifier = modifier.padding(end = 6.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    )
}
