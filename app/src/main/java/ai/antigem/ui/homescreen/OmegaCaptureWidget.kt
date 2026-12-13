package ai.antigem.ui.homescreen

import android.content.Context
import android.content.Intent
import ai.antigem.MainActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider

/**
 * OMEGA Quick Capture home-screen widget: a clean horizontal OLED dock with
 * Speak / Queue / Ego buttons that open the app straight into voice capture,
 * the Mission Queue, or Ego Browser.
 */
class OmegaCaptureWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { OmegaCaptureContent() }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        provideContent { OmegaCaptureContent() }
    }

    companion object {
        // Distinct actions prevent Android PendingIntent.filterEquals() from colliding the 3 buttons.
        const val ACTION_OMEGA_SPEAK = "ai.antigem.action.OMEGA_SPEAK"
        const val ACTION_OMEGA_QUEUE = "ai.antigem.action.OMEGA_QUEUE"
        const val ACTION_OMEGA_EGO = "ai.antigem.action.OMEGA_EGO"
    }
}

class OmegaCaptureWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OmegaCaptureWidget()
}

@Composable
private fun OmegaCaptureContent() {
    val ctx = LocalContext.current

    val speakIntent = Intent(ctx, MainActivity::class.java).apply {
        action = OmegaCaptureWidget.ACTION_OMEGA_SPEAK
        putExtra("omega_open_missions", true)
        putExtra("omega_quick_voice", true)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val queueIntent = Intent(ctx, MainActivity::class.java).apply {
        action = OmegaCaptureWidget.ACTION_OMEGA_QUEUE
        putExtra("omega_open_missions", true)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val egoIntent = Intent(ctx, MainActivity::class.java).apply {
        action = OmegaCaptureWidget.ACTION_OMEGA_EGO
        putExtra("omega_open_ego", true)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(16.dp)
            .background(ColorProvider(Color(0xFF000000)))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .cornerRadius(12.dp)
                .background(ColorProvider(Color(0xFF22D3EE)))
                .clickable(actionStartActivity(speakIntent))
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Speak",
                style = TextStyle(
                    color = ColorProvider(Color(0xFF000000)),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )
        }
        Spacer(modifier = GlanceModifier.width(8.dp))
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .cornerRadius(12.dp)
                .background(ColorProvider(Color(0xFF0D1014)))
                .clickable(actionStartActivity(queueIntent))
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Queue",
                style = TextStyle(
                    color = ColorProvider(Color(0xFFFFFFFF)),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )
        }
        Spacer(modifier = GlanceModifier.width(8.dp))
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .cornerRadius(12.dp)
                .background(ColorProvider(Color(0xFF0D1014)))
                .clickable(actionStartActivity(egoIntent))
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Ego",
                style = TextStyle(
                    color = ColorProvider(Color(0xFF22D3EE)),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )
        }
    }
}
