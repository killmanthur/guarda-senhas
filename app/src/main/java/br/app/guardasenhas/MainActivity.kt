package br.app.guardasenhas

import android.os.Bundle
import androidx.activity.compose.setContent
import br.app.guardasenhas.ui.App
import br.app.guardasenhas.ui.AppTheme

class MainActivity : VaultActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppTheme { App(model) } }
    }
}
