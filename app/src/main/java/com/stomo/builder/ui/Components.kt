package com.stomo.builder.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.padding(4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

enum class CheckLevel { OK, WARN, FAIL }

@Composable
fun CheckRow(label: String, level: CheckLevel, detail: String?) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun ToggleRow(label: String, subtitle: String, value: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.material3.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = value, onCheckedChange = onChange)
        Column {
            Text(label)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
    }
}
