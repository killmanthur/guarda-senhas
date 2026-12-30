package br.app.guardasenhas

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import br.app.guardasenhas.ui.App
import br.app.guardasenhas.ui.AppTheme

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        protectWindow()
        setContent { AppTheme { App(model) } }
    }
}

/** Para toda tela que mostra o cofre. */
fun ComponentActivity.protectWindow() {
    // Sem print, gravação ou miniatura nos apps recentes: senhas e palavras de recuperação aparecem na tela.
    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    // Nem outro gerenciador de senhas deve ler ou guardar o que se digita aqui.
    window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    enableEdgeToEdge()
}
