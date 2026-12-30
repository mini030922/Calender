package app.calender.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.calender.R
import app.calender.domain.label
import app.calender.domain.short
import app.calender.domain.relativeDay
import app.calender.sync.ConflictEntity
import app.calender.sync.SyncState
import app.calender.update.UpdateState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val DEFAULT_REPO = "mini030922/Calender_data"

@Composable
fun SettingsScreen(
    state: SyncState, pending: Int, conflicts: List<ConflictEntity>, is24: Boolean,
    onConnect: (repo: String, token: String) -> Unit, onSync: () -> Unit, onDisconnect: () -> Unit, onOpenTokenPage: () -> Unit, onClose: () -> Unit,
    update: UpdateState = UpdateState(""), onCheckUpdate: () -> Unit = {}, onInstallUpdate: () -> Unit = {},
) {
    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize(), color = palette.bg) {
        Column(Modifier.systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), "닫기", tint = palette.ink) }
                Text("설정", Modifier.padding(start = 4.dp).semantics { heading() }, color = palette.ink, style = Type.heading)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (update.available != null) {
                    Update(update, onCheckUpdate, onInstallUpdate)
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = palette.line)
                }
                Text("동기화", Modifier.semantics { heading() }, color = palette.ink, style = Type.heading)
                if (state.connected) Connected(state, pending, is24, onSync, onDisconnect, onConnect) else Connect(state, onConnect, onOpenTokenPage)
                if (conflicts.isNotEmpty()) Conflicts(conflicts)
                if (update.available == null) {
                    HorizontalDivider(Modifier.padding(top = 12.dp), color = palette.line)
                    Update(update, onCheckUpdate, onInstallUpdate)
                }
            }
        }
    }
}

@Composable
private fun Update(state: UpdateState, onCheck: () -> Unit, onInstall: () -> Unit) {
    Text(state.available?.let { "새 버전 ${it.version}" } ?: "앱 정보", Modifier.padding(top = 4.dp).semantics { heading() }, color = palette.ink, style = Type.heading)
    Info("지금 버전", state.version)
    state.error?.let { Text(it, color = palette.sunday, style = Type.label) }
    if (state.available != null) {
        if (state.available.notes.isNotEmpty()) Text(state.available.notes, color = palette.ink, style = Type.label)
        Button(onClick = onInstall, Modifier.fillMaxWidth().height(48.dp), enabled = state.progress == null) {
            Text(state.progress?.let { "내려받는 중 $it%" } ?: "업데이트", style = Type.bodyStrong)
        }
    } else {
        if (state.checked && state.error == null && !state.checking) Text("최신 버전이에요", color = palette.sub, style = Type.label)
        TextButton(onClick = onCheck, Modifier.offset(x = (-12).dp).padding(bottom = 16.dp), enabled = !state.checking) { Text(if (state.checking) "확인하는 중" else "업데이트 확인", style = Type.bodyStrong) }
    }
}

@Composable
private fun Connected(state: SyncState, pending: Int, is24: Boolean, onSync: () -> Unit, onDisconnect: () -> Unit, onConnect: (String, String) -> Unit) {
    var token by remember { mutableStateOf("") }
    Column {
        Text(
            when { state.running -> "맞추는 중"; state.error != null -> "확인이 필요해요"; state.last == null -> "아직 맞추지 않았어요"; else -> "모두 맞췄어요" },
            color = if (state.error != null) palette.sunday else palette.ink, style = Type.title,
        )
        state.error?.let { Text(it, Modifier.padding(top = 4.dp), color = palette.sunday, style = Type.label) }
    }
    Info("저장소", state.repo.orEmpty())
    Info("마지막 동기화", state.last?.let { whenText(it, is24) } ?: "없음")
    Info("올릴 변경", if (pending == 0) "없음" else "${pending}개")
    Button(onClick = onSync, Modifier.fillMaxWidth().height(48.dp), enabled = !state.running) { Text("지금 동기화", style = Type.bodyStrong) }
    if (state.error != null) {
        Field("새 토큰", token, { token = it }, secret = true)
        TextButton(onClick = { onConnect(state.repo!!, token.trim()) }, enabled = token.isNotBlank() && !state.running) { Text("토큰 바꾸기", style = Type.bodyStrong) }
    }
    TextButton(onClick = onDisconnect, Modifier.offset(x = (-12).dp)) { Text("연결 끊기", color = palette.sunday, style = Type.bodyStrong) }
    Text("연결을 끊어도 이 폰의 일정은 지워지지 않아요.", color = palette.sub, style = Type.label)
}

@Composable
private fun Connect(state: SyncState, onConnect: (String, String) -> Unit, onOpenTokenPage: () -> Unit) {
    var repo by remember { mutableStateOf(DEFAULT_REPO) }
    var token by remember { mutableStateOf("") }
    val valid = Regex("[A-Za-z0-9-]+/[A-Za-z0-9._-]+").matches(repo.trim()) && token.isNotBlank()
    Text("GitHub 저장소에 일정을 두면 다른 기기와 함께 볼 수 있어요.", color = palette.sub, style = Type.body)
    Field("저장소", repo, { repo = it })
    Field("토큰", token, { token = it }, secret = true)
    TextButton(onClick = onOpenTokenPage, Modifier.offset(x = (-12).dp)) { Text("GitHub에서 토큰 만들기", style = Type.bodyStrong) }
    Text("일정 저장소 하나만 고르고, 권한은 Contents를 Read and write로 주세요. 토큰은 이 폰에 암호화해서 보관해요.", color = palette.sub, style = Type.label)
    Button(onClick = { onConnect(repo.trim(), token.trim()) }, Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp), enabled = valid && !state.running) { Text("연결", style = Type.bodyStrong) }
}

@Composable
private fun Conflicts(list: List<ConflictEntity>) {
    HorizontalDivider(Modifier.padding(top = 12.dp), color = palette.line)
    Text("겹친 수정", Modifier.padding(top = 8.dp).semantics { heading() }, color = palette.ink, style = Type.heading)
    Text("두 기기에서 같은 곳을 다르게 고쳐서 나중 것을 남긴 기록이에요.", color = palette.sub, style = Type.label)
    list.take(30).forEach { c ->
        Column(Modifier.padding(vertical = 4.dp)) {
            Text(c.title.ifBlank { "제목 없음" }, color = palette.ink, style = Type.bodyStrong)
            Text("${fieldName(c.field)}: ${if (c.kept == "local") "이 폰" else "다른 기기"}의 내용을 남겼어요", color = palette.sub, style = Type.label)
        }
    }
}

private fun fieldName(field: String) = when (field) {
    "time", "when" -> "날짜와 시간"; "title" -> "제목"; "note" -> "메모"; "color" -> "라벨"; "reminders" -> "알림"
    "done" -> "완료"; "deleted" -> "삭제"; else -> "내용"
}

private fun whenText(at: Instant, is24: Boolean): String {
    val t = at.atZone(ZoneId.systemDefault())
    return "${relativeDay(t.toLocalDate(), LocalDate.now()) ?: t.toLocalDate().short()} ${t.toLocalTime().label(is24)}"
}

@Composable
private fun Info(name: String, value: String) = Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), color = palette.sub, style = Type.body)
    Text(value, color = palette.ink, style = Type.bodyStrong)
}

@Composable
private fun Field(name: String, value: String, onChange: (String) -> Unit, secret: Boolean = false) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(name, color = palette.sub, style = Type.labelStrong)
    BasicTextField(
        value, onChange,
        Modifier.fillMaxWidth().background(palette.surface, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 14.dp).semantics { contentDescription = name },
        textStyle = Type.body.copy(color = palette.ink), singleLine = true, cursorBrush = SolidColor(palette.accent),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Uri, autoCorrectEnabled = false),
    )
}

/** 색 머리 위의 설정 버튼. 확인할 문제가 있으면 빨간 점, 새 버전이 있으면 초록 점을 붙인다. */
@Composable
fun SettingsButton(problem: Boolean, update: Boolean = false, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Box {
            Icon(painterResource(R.drawable.ic_sync), if (problem) "설정, 동기화 확인 필요" else if (update) "설정, 새 버전 있음" else "설정", tint = Color.White)
            if (problem || update) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(Color.White, CircleShape).padding(1.5.dp).background(if (problem) DueLight.dot else palette.accent, CircleShape))
        }
    }
}
