package com.damianrdev.sinapsis.system

import android.content.ComponentName
import android.content.Intent
import android.graphics.RectF
import android.os.Bundle
import android.os.Message
import android.os.UserHandle

/**
 * Al salir de una app con el gesto de inicio, el sistema le pregunta al launcher dónde está su ícono y lleva la ventana
 * hasta ahí. Es el contrato público de Launcher3 (GestureNavContract): si nadie contesta, la ventana se desvanece en
 * cualquier lado y el inicio aparece por separado.
 */
class ReturnToIcon private constructor(val component: ComponentName, val user: UserHandle, private val reply: Message) {

    /** [to] en píxeles de pantalla. Se puede contestar aunque la ventana ya esté en vuelo: corrige el rumbo. */
    fun land(to: RectF) {
        val m = Message.obtain()
        m.copyFrom(reply)
        m.data = Bundle().apply { putParcelable("gesture_nav_contract_icon_position", to) }
        runCatching { m.replyTo.send(m) }
    }

    companion object {
        private const val EXTRA = "gesture_nav_contract_v1"

        /** Lo saca del intent: cada pedido vale para un solo regreso. */
        fun from(intent: Intent): ReturnToIcon? = runCatching {
            val b = intent.getBundleExtra(EXTRA) ?: return null
            intent.removeExtra(EXTRA)
            val c = b.getParcelable(Intent.EXTRA_COMPONENT_NAME, ComponentName::class.java) ?: return null
            val u = b.getParcelable(Intent.EXTRA_USER, UserHandle::class.java) ?: return null
            val m = b.getParcelable("android.intent.extra.REMOTE_CALLBACK", Message::class.java) ?: return null
            if (m.replyTo == null) null else ReturnToIcon(c, u, m)
        }.getOrNull()
    }
}
