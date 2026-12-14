package com.studylock.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.studylock.app.R
import com.studylock.app.StudyLockApp
import com.studylock.app.blocking.LockSnapshot
import com.studylock.app.data.db.TaskStatus
import com.studylock.app.data.db.TaskWithDetails
import com.studylock.app.ui.MainActivity
import kotlinx.coroutines.flow.combine

class TasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TasksWidget()
}

/** What the widget shows; derived from the same Room data as the app. */
data class WidgetState(
    val pending: List<Pair<String, TaskStatus>>,
    val total: Int,
    val done: Int,
    val locked: Boolean,
) {
    companion object {
        fun from(tasks: List<TaskWithDetails>, lock: LockSnapshot) = WidgetState(
            pending = tasks.filter { it.task.status != TaskStatus.COMPLETED }.map { it.task.title to it.task.status },
            total = tasks.size,
            done = tasks.count { it.task.status == TaskStatus.COMPLETED },
            locked = lock.isLocked,
        )
    }
}

private val White = ColorProvider(Color.White)
private val Soft = ColorProvider(Color(0xCCFFFFFF))
private val Faint = ColorProvider(Color(0x99FFFFFF))

/**
 * "Dusk" home-screen widget: gradient card, big count of tasks left, progress bar and the
 * next few tasks. Turns mint green when everything is done. Tapping it opens StudyLock.
 */
class TasksWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as StudyLockApp).container
        val state = combine(container.taskRepository.observeActiveTasks(), container.lockState.snapshot, WidgetState::from)
        provideContent {
            val s by state.collectAsState(initial = null)
            s?.let { Content(it) }
        }
    }

    @Composable
    private fun Content(s: WidgetState) {
        val size = LocalSize.current
        val allDone = s.total > 0 && s.pending.isEmpty()
        Column(
            GlanceModifier.fillMaxSize()
                .background(ImageProvider(if (allDone) R.drawable.widget_bg_done else R.drawable.widget_bg))
                .padding(16.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Header(s)
            Spacer(GlanceModifier.height(8.dp))
            when {
                s.total == 0 -> Message("Ödev yok", "Bir görev ekleyerek çalışmaya başla ✦")
                allDone -> Message("Hepsi bitti ✨", "${s.total} görev tamamlandı. Uygulamaların açık.")
                else -> {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "${s.pending.size}",
                            style = TextStyle(color = White, fontSize = 40.sp, fontWeight = FontWeight.Bold),
                        )
                        Spacer(GlanceModifier.width(8.dp))
                        Text(
                            "görev kaldı",
                            style = TextStyle(color = Soft, fontSize = 15.sp),
                            modifier = GlanceModifier.padding(bottom = 8.dp),
                        )
                    }
                    LinearProgressIndicator(
                        progress = s.done.toFloat() / s.total,
                        modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                        color = White,
                        backgroundColor = ColorProvider(Color(0x33FFFFFF)),
                    )
                    if (size.height >= MEDIUM.height) {
                        Spacer(GlanceModifier.height(10.dp))
                        val maxRows = if (size.height >= LARGE.height) 5 else 2
                        s.pending.take(maxRows).forEach { (title, status) ->
                            TaskRow(title, status)
                            Spacer(GlanceModifier.height(6.dp))
                        }
                        if (s.pending.size > maxRows) {
                            Text("+${s.pending.size - maxRows} daha", style = TextStyle(color = Faint, fontSize = 12.sp))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Header(s: WidgetState) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "StudyLock",
                style = TextStyle(color = Soft, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                modifier = GlanceModifier.defaultWeight(),
            )
            Box(
                GlanceModifier.background(ImageProvider(R.drawable.widget_pill)).padding(horizontal = 10.dp, vertical = 3.dp),
            ) {
                Text(
                    if (s.locked) "🔒 Kilitli" else "🔓 Açık",
                    style = TextStyle(color = White, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                )
            }
        }
    }

    @Composable
    private fun Message(title: String, body: String) {
        Spacer(GlanceModifier.height(4.dp))
        Text(title, style = TextStyle(color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold))
        Spacer(GlanceModifier.height(4.dp))
        Text(body, style = TextStyle(color = Soft, fontSize = 13.sp), maxLines = 2)
    }

    @Composable
    private fun TaskRow(title: String, status: TaskStatus) {
        val (mark, hint) = when (status) {
            TaskStatus.VERIFYING -> "◐" to "kontrol ediliyor"
            TaskStatus.REJECTED -> "✕" to "reddedildi"
            else -> "○" to null
        }
        Row(
            GlanceModifier.fillMaxWidth().background(ImageProvider(R.drawable.widget_row))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(mark, style = TextStyle(color = White, fontSize = 13.sp))
            Spacer(GlanceModifier.width(8.dp))
            Text(title, style = TextStyle(color = White, fontSize = 13.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            hint?.let { Text(it, style = TextStyle(color = Faint, fontSize = 11.sp), maxLines = 1) }
        }
    }

    companion object {
        private val SMALL = DpSize(110.dp, 110.dp)
        private val MEDIUM = DpSize(180.dp, 180.dp)
        private val LARGE = DpSize(250.dp, 280.dp)
    }
}
