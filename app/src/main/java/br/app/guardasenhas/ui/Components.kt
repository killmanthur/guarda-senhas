package br.app.guardasenhas.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.app.guardasenhas.R

enum class ButtonKind { MAIN, SECONDARY, DANGER }

@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    kind: ButtonKind = ButtonKind.MAIN,
    icon: Int? = null,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val (background, content) = when (kind) {
        ButtonKind.MAIN -> colors.primaryContainer to colors.onPrimaryContainer
        ButtonKind.SECONDARY -> colors.surfaceContainerHigh to colors.onSurface
        ButtonKind.DANGER -> colors.errorContainer to colors.onErrorContainer
    }
    Button(
        onClick,
        modifier.heightIn(min = 48.dp),
        enabled,
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.buttonColors(background, content),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text)
    }
}

/** Quadro com borda fina, a moldura de quase tudo no app. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(
    modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), content = content)
}

/** Quadro com ícone, título e explicação, e as ações abaixo do texto. */
@Composable
fun Section(icon: Int, title: String, text: String, actions: @Composable ColumnScope.() -> Unit) = Panel {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(painterResource(icon), null, Modifier.size(28.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Muted(text)
        }
    }
    actions()
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodyMedium,
)

@Composable
fun Warning(text: String, onClick: (() -> Unit)? = null) = Note(
    text, R.drawable.ic_warning,
    MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, onClick,
)

/** Um conselho, sem o alarme do [Warning]. [open]: se o texto pode ser recolhido, diz se está inteiro. */
@Composable
fun Hint(text: String, onClick: (() -> Unit)? = null, open: Boolean? = null) = Note(
    text, R.drawable.ic_health,
    MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant, onClick, open,
)

@Composable
private fun Note(
    text: String, icon: Int, background: Color, content: Color, onClick: (() -> Unit)?, open: Boolean? = null,
) = Surface(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    color = background, contentColor = content, shape = MaterialTheme.shapes.small,
) {
    Row(Modifier.padding(12.dp), Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(icon), null, Modifier.size(20.dp))
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (open != null) Icon(
            painterResource(if (open) R.drawable.ic_collapse else R.drawable.ic_expand),
            stringResource(if (open) R.string.hide else R.string.show), Modifier.size(20.dp),
        )
    }
}

@Composable
fun IconTile(icon: Int) = Surface(
    Modifier.size(44.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    shape = MaterialTheme.shapes.small,
) {
    Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(24.dp)) }
}

@Composable
fun ActionIcon(icon: Int, label: Int, tint: Color = LocalContentColor.current, onClick: () -> Unit) = IconButton(onClick) {
    Icon(painterResource(icon), stringResource(label), tint = tint)
}
