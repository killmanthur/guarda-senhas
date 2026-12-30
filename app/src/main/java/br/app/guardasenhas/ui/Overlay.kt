package br.app.guardasenhas.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.app.guardasenhas.AppViewModel
import br.app.guardasenhas.Screen

/** O cofre em uma folha sobre o app que pediu a senha. Enquanto só se espera a digital, nem a folha aparece. */
@Composable
fun Overlay(model: AppViewModel, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
    val screen by model.screen.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val isWaiting = when (val current = screen) {
        Screen.Loading -> true
        is Screen.Locked -> current.fingerprintWorks && current.askNow && !model.fingerprintDeclined && message == null
        else -> false
    }
    Surface(
        Modifier.fillMaxWidth().fillMaxHeight(0.88f).alpha(if (isWaiting) 0f else 1f).consumeWindowInsets(WindowInsets.statusBars),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        content = content,
    )
}
