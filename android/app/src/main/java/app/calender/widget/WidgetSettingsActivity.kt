package app.calender.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import app.calender.ui.MonthColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.calender.domain.long
import app.calender.ui.CalenderTheme
import app.calender.ui.EventColor
import app.calender.ui.Type
import app.calender.ui.palette
import app.calender.ui.shade
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

/** 위젯을 길게 눌러 여는 설정. 실제 배경화면 위에서 불투명도를 맞춘다. */
class WidgetSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(Activity.RESULT_CANCELED, result)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        setContent {
            CalenderTheme {
                WidgetSettings(Widgets.opacity(this, id), ::finish) { percent ->
                    Widgets.setOpacity(this, id, percent)
                    lifecycleScope.launch {
                        Widgets.refresh(applicationContext)
                        setResult(Activity.RESULT_OK, result)
                        finish()
                    }
                }
            }
        }
    }
}

@Composable
fun WidgetSettings(initial: Int, onClose: () -> Unit, onApply: (Int) -> Unit) {
    var percent by remember { mutableIntStateOf(initial) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Sample(percent) }
        Surface(color = palette.bg, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
            Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 16.dp)) {
                Row {
                    Text("위젯 불투명도", Modifier.weight(1f), color = palette.ink, style = Type.heading)
                    Text("$percent%", color = palette.sub, style = Type.heading)
                }
                Slider(
                    percent.toFloat(), { percent = (it / 5).roundToInt() * 5 }, Modifier.padding(top = 8.dp).semantics { contentDescription = "위젯 불투명도" },
                    valueRange = 0f..100f,
                )
                Text("낮출수록 배경화면이 더 비쳐 보여요.", color = palette.sub, style = Type.label)
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onClose) { Text("취소", style = Type.bodyStrong) }
                    Button(onClick = { onApply(percent) }, Modifier.padding(start = 8.dp)) { Text("적용", style = Type.bodyStrong) }
                }
            }
        }
    }
}

@Composable
private fun Sample(percent: Int) {
    val today = remember { LocalDate.now() }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(palette.bg.copy(alpha = percent / 100f))) {
        Row(
            Modifier.fillMaxWidth().background(MonthColor.head(today.monthValue, palette.dark)).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${today.dayOfMonth}일", color = Color.White, style = Type.title)
            Text(today.dayOfWeek.long(), Modifier.padding(start = 8.dp), color = MonthColor.headSub(today.monthValue, palette.dark), style = Type.body)
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SampleRow("오전 10:00", "팀 회의", EventColor.BLUE)
            SampleRow("오후 6:30", "저녁 약속", EventColor.DEFAULT)
        }
    }
}

@Composable
private fun SampleRow(time: String, title: String, color: EventColor) {
    val shade = color.shade
    Row(
        Modifier.fillMaxWidth().background(shade.soft, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(time, Modifier.width(84.dp), color = shade.text, style = Type.label)
        Text(title, color = shade.text, style = Type.bodyStrong)
    }
}
