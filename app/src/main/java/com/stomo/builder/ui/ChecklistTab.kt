package com.stomo.builder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stomo.builder.model.BuildOptions
import com.stomo.builder.model.FlagCatalog
import com.stomo.builder.model.Feature

/**
 * Explicit flag checklist. Each row shows the exact token that gets added to the
 * command line when ticked, so you always know what you are sending.
 */
@Composable
fun ChecklistTab(vm: MainViewModel) {
    val options by vm.options.collectAsStateWithLifecycle()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionCard("Features — tick to KEEP (unticked adds --no-* flag)") {
                Feature.entries.forEach { f ->
                    FlagRow(
                        checked = options.isEnabled(f),
                        title = "[${f.number}] ${f.label}",
                        flagText = "unticked → ${f.disableFlag}",
                        subtitle = f.description
                    ) { v -> vm.toggleFeature(f, v) }
                }
            }
        }
        item {
            SectionCard("Flags — tick to ADD") {
                FlagCatalog.advanced.forEach { spec ->
                    FlagRow(
                        checked = spec.get(options),
                        title = spec.label,
                        flagText = "ticked → ${spec.flagWhenChecked}",
                        subtitle = spec.group
                    ) { v -> vm.update { spec.set(it, v) } }
                }
            }
        }
        item {
            SectionCard("Command that will run") {
                Text(
                    vm.commandPreview,
                    fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun FlagRow(
    checked: Boolean, title: String, flagText: String, subtitle: String?, onChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(flagText, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                color = MaterialTheme.colorScheme.primary)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
