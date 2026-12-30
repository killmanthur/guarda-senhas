package br.app.guardasenhas

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels

/** Base de toda tela que mostra o cofre: esconde o conteúdo de outros apps e avisa quando alguém está usando. */
abstract class VaultActivity : ComponentActivity() {
    protected val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Sem print, gravação ou miniatura nos apps recentes: senhas e palavras de recuperação aparecem na tela.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        // Nem outro gerenciador de senhas deve ler ou guardar o que se digita aqui.
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        // O app é sempre escuro: ícones claros nas barras do sistema, mesmo com o celular no tema claro.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
    }

    override fun onStart() {
        super.onStart()
        model.onVisible(true)
    }

    override fun onStop() {
        super.onStop()
        model.onVisible(false)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        model.touched()
    }
}
