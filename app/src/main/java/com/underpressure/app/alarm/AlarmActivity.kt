package com.underpressure.app.alarm

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.underpressure.app.MainActivity
import com.underpressure.app.data.Prefs
import com.underpressure.app.data.Slot
import com.underpressure.app.ui.PulseRings
import com.underpressure.app.ui.UnderPressureTheme
import com.underpressure.app.data.hhmm
import com.underpressure.app.ui.icon
import java.time.LocalDateTime

/** Pantalla completa que aparece sobre la pantalla bloqueada cuando suena la alarma. */
class AlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val slot = Slot.fromKey(intent.getStringExtra(AlarmScheduler.EXTRA_SLOT))
        val snoozeMin = Prefs(this).snoozeMinutes
        setContent {
            UnderPressureTheme {
                AlarmContent(
                    slot = slot,
                    snoozeMinutes = snoozeMin,
                    onOpen = { openApp(slot) },
                    onSnooze = { snooze(slot, snoozeMin) },
                    onDismiss = {
                        Notifications.cancelAlarm(this, slot)
                        finish()
                    },
                )
            }
        }
    }

    private fun openApp(slot: Slot) {
        Notifications.cancelAlarm(this, slot)
        val open = {
            startActivity(Notifications.openAppIntent(this, slot))
            finish()
        }
        val km = getSystemService(KeyguardManager::class.java)
        if (km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = open()
                override fun onDismissError() = open()
            })
        } else {
            open()
        }
    }

    private fun snooze(slot: Slot, minutes: Int) {
        Notifications.cancelAlarm(this, slot)
        AlarmScheduler.snooze(this, slot)
        Toast.makeText(this, "Te aviso de nuevo en $minutes min", Toast.LENGTH_SHORT).show()
        finish()
    }
}

@Composable
private fun AlarmContent(
    slot: Slot,
    snoozeMinutes: Int,
    onOpen: () -> Unit,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF14213D), Color(0xFF3A0F1A))))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
            PulseRings(Modifier.fillMaxSize(), Color(0xFFE63946))
            Icon(slot.icon, null, Modifier.size(56.dp), tint = Color(0xFFFFD180))
        }
        Spacer(Modifier.height(16.dp))
        Text(hhmm(LocalDateTime.now()), color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Light)
        Text(slot.longLabel, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(28.dp))
        Text(
            "¡Hora de medir tu presión!",
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Siéntate tranquilo unos minutos, con el brazo apoyado a la altura del corazón.",
            color = Color.White.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(40.dp))
        Button(
            onClick = onOpen,
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE63946), contentColor = Color.White),
        ) { Text("Abrir la app", style = MaterialTheme.typography.titleMedium) }
        Spacer(Modifier.height(12.dp))
        FilledTonalButton(onClick = onSnooze, modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().height(52.dp)) {
            Text("Posponer $snoozeMinutes min")
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onDismiss) { Text("Descartar", color = Color.White.copy(alpha = 0.8f)) }
    }
}
