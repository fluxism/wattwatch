package io.github.fluxism.wattwatch.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.github.fluxism.wattwatch.ui.theme.WattColors

/** A single accessible target for the label and icon. Keep switches and action buttons outside. */
@Composable
fun HelpLink(
    topic: HelpTopic,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true,
    content: @Composable RowScope.() -> Unit = {},
) {
    var open by rememberSaveable(topic) { mutableStateOf(false) }
    Row(
        modifier = modifier
            .clickable(role = Role.Button, onClickLabel = "Explain ${topic.title}") { open = true }
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
        if (showIcon) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = "About ${topic.title}",
                tint = WattColors.Cobalt,
                modifier = Modifier.size(20.dp),
            )
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = WattColors.SurfaceCard,
            titleContentColor = WattColors.InkPrimary,
            textContentColor = WattColors.InkSecondary,
            title = { Text(topic.title, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    topic.sections.forEach { (label, explanation) ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(label, style = MaterialTheme.typography.titleSmall, color = WattColors.InkPrimary)
                            Text(explanation, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Got it") } },
        )
    }
}

@Composable
fun HelpHeading(
    topic: HelpTopic,
    modifier: Modifier = Modifier,
    title: String = topic.title,
    style: TextStyle = MaterialTheme.typography.titleMedium,
) {
    HelpLink(topic, modifier.fillMaxWidth()) {
        Text(title, style = style, modifier = Modifier.weight(1f))
    }
}
