package com.damianrdev.sinapsis.ui

import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.damianrdev.sinapsis.LauncherApp
import com.damianrdev.sinapsis.data.AppRef

/** Atiende "Agregar a la pantalla de inicio" pedido por otras apps (por ejemplo, un sitio desde Chrome). */
class PinItemActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LauncherApp
        val req = getSystemService(LauncherApps::class.java).getPinItemRequest(intent)
        val info = req?.takeIf { it.isValid && it.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT }?.shortcutInfo
        if (req == null || info == null) {
            Toast.makeText(this, "Agregá este widget desde el menú del launcher", Toast.LENGTH_LONG).show(); finish(); return
        }
        setContent {
            PixelTheme {
                AlertDialog(
                    onDismissRequest = ::finish, title = { Text("¿Agregar al inicio?") }, text = { Text((info.shortLabel ?: info.longLabel ?: "").toString()) },
                    confirmButton = {
                        Button({
                            // Un pedido mal armado por la otra app hace que el sistema lo rechace con una excepción.
                            if (runCatching { req.accept() }.getOrDefault(false)) {
                                val serial = getSystemService(android.os.UserManager::class.java).getSerialNumberForUser(info.userHandle)
                                val ref = AppRef((info.activity?.flattenToString() ?: "${info.`package`}/."), serial, info.id)
                                app.home.addApp(ref, 0)
                                app.apps.pinShortcut(ref, app.home.allRefs())
                            } else Toast.makeText(this, "No se pudo agregar", Toast.LENGTH_SHORT).show()
                            finish()
                        }) { Text("Agregar") }
                    },
                    dismissButton = { TextButton(::finish) { Text("Cancelar") } }
                )
            }
        }
    }
}
