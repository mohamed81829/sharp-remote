package com.mohamed.sharpremote

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mohamed.sharpremote.tv.LinkState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SharpRemoteApp(vm: RemoteViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF101010)) {
            when (ui.screen) {
                Screen.SETUP -> SetupScreen(ui, vm)
                Screen.PAIRING -> PairingScreen(ui, vm)
                Screen.REMOTE -> RemoteScreen(ui, vm)
            }
        }
    }
}

// ---------------------------------------------------------------- setup

@Composable
fun SetupScreen(ui: UiState, vm: RemoteViewModel) {
    var ip by remember { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("ريموت شارب", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("اتأكد إن الموبايل والشاشة على نفس الواي فاي.", color = Color.Gray)
        Button(onClick = { vm.startDiscovery() }) { Text("ابحث عن الشاشة") }
        if (ui.devices.isEmpty()) {
            Text("بدوّر على الشاشات…", color = Color.Gray)
        }
        ui.devices.forEach { d ->
            OutlinedButton(onClick = { vm.selectDevice(d.host) }, modifier = Modifier.fillMaxWidth()) {
                Text("${d.name}  (${d.host})")
            }
        }
        HorizontalDivider()
        Text("أو اكتب عنوان IP للشاشة يدويًا")
        OutlinedTextField(
            value = ip,
            onValueChange = { ip = it.trim() },
            label = { Text("مثال: 192.168.1.20") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { vm.selectDevice(ip) }, enabled = ip.isNotBlank()) { Text("اتصال") }
    }
}

// ---------------------------------------------------------------- pairing

@Composable
fun PairingScreen(ui: UiState, vm: RemoteViewModel) {
    var code by remember { mutableStateOf("") }
    BackHandler { vm.toSetup() }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("ربط الشاشة", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        when (ui.pairState) {
            PairState.CONNECTING -> {
                CircularProgressIndicator()
                Text("بتصل بالشاشة…")
            }
            PairState.WAIT_CODE -> {
                Text("المفروض يظهر على الشاشة كود من 6 خانات (أرقام وحروف). اكتبه هنا:")
                OutlinedTextField(
                    value = code,
                    onValueChange = { v ->
                        code = v.uppercase().filter { c -> c.isDigit() || c in 'A'..'F' }.take(6)
                    },
                    label = { Text("الكود") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { vm.submitCode(code) }, enabled = code.length == 6) { Text("تأكيد") }
            }
            PairState.VERIFYING -> {
                CircularProgressIndicator()
                Text("بتأكد من الكود…")
            }
            PairState.ERROR -> {
                Text(ui.message ?: "حصل خطأ")
                Button(onClick = { vm.startPairing(ui.host ?: "") }) { Text("حاول تاني") }
            }
        }
        TextButton(onClick = { vm.toSetup() }) { Text("رجوع") }
    }
}

// ---------------------------------------------------------------- remote

private val BodyBrush = Brush.verticalGradient(listOf(Color(0xFF3A3C41), Color(0xFF1C1D20)))
private val BtnBg = Color(0xFF0F1012)

@Composable
fun RemoteScreen(ui: UiState, vm: RemoteViewModel) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StatusBar(ui, vm)
        Spacer(Modifier.height(10.dp))
        // Keep the remote's physical layout left-to-right even on Arabic phones.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            RemoteBody(vm)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun StatusBar(ui: UiState, vm: RemoteViewModel) {
    val (dot, text) = when (ui.link) {
        LinkState.READY -> Color(0xFF43A047) to "متصل"
        LinkState.CONNECTING -> Color(0xFFFFB300) to "بتوصّل…"
        LinkState.NEEDS_PAIRING -> Color(0xFFE53935) to "محتاج ربط من جديد"
        LinkState.FAILED -> Color(0xFFE53935) to (ui.message ?: "تعذّر الاتصال")
        LinkState.CLOSED -> Color(0xFFE53935) to "انقطع الاتصال"
        LinkState.IDLE -> Color(0xFF9E9E9E) to "غير متصل"
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(8.dp))
            Text(text, fontSize = 14.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.toSetup() }) { Text("تغيير الشاشة") }
        }
        ui.notice?.let { Text(it, fontSize = 13.sp, color = Color(0xFF90CAF9)) }
        when (ui.link) {
            LinkState.NEEDS_PAIRING ->
                Button(onClick = { vm.startPairing(ui.host ?: "") }) { Text("اربط الشاشة") }
            LinkState.FAILED, LinkState.CLOSED, LinkState.IDLE ->
                OutlinedButton(onClick = { vm.connect() }) { Text("إعادة الاتصال") }
            else -> {}
        }
    }
}

@Composable
private fun Lbl(text: String, size: TextUnit = 10.sp, color: Color = Color(0xFFDDDDDD)) {
    Text(
        text,
        color = color,
        fontSize = size,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        lineHeight = size * 1.15f
    )
}

@Composable
private fun RemoteBtn(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    color: Color = BtnBg,
    repeat: Boolean = false,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    val currentClick by rememberUpdatedState(onClick)
    Box(
        modifier
            .alpha(if (pressed) 0.55f else 1f)
            .clip(shape)
            .background(color)
            .pointerInput(repeat) {
                detectTapGestures(onPress = {
                    pressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentClick()
                    val job = if (repeat) {
                        scope.launch {
                            delay(450)
                            while (true) {
                                currentClick()
                                delay(130)
                            }
                        }
                    } else null
                    tryAwaitRelease()
                    job?.cancel()
                    pressed = false
                })
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun KeyRow(
    vm: RemoteViewModel,
    keys: List<Pair<String, Int>>,
    fontSize: TextUnit = 9.sp,
    height: Dp = 36.dp
) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        keys.forEach { (label, code) ->
            RemoteBtn(Modifier.weight(1f).height(height), onClick = { vm.key(code) }) {
                Lbl(label, fontSize)
            }
        }
    }
}

@Composable
private fun Pill(top: String, mid: String, bottom: String, onUp: () -> Unit, onDown: () -> Unit) {
    Column(
        Modifier
            .width(56.dp)
            .height(124.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(BtnBg),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        RemoteBtn(
            Modifier.fillMaxWidth().weight(1f),
            shape = RectangleShape, color = Color.Transparent, repeat = true, onClick = onUp
        ) { Lbl(top, 20.sp, Color.White) }
        Lbl(mid, 11.sp)
        RemoteBtn(
            Modifier.fillMaxWidth().weight(1f),
            shape = RectangleShape, color = Color.Transparent, repeat = true, onClick = onDown
        ) { Lbl(bottom, 20.sp, Color.White) }
    }
}

@Composable
private fun RemoteBody(vm: RemoteViewModel) {
    Column(
        Modifier
            .width(300.dp)
            .clip(RoundedCornerShape(40.dp))
            .background(BodyBrush)
            .padding(horizontal = 22.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ----- power + two small buttons
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RemoteBtn(
                Modifier.size(46.dp), shape = CircleShape, color = Color(0xFFD32F2F),
                onClick = { vm.key(KeyEvent.KEYCODE_POWER) }
            ) {
                Canvas(Modifier.size(20.dp)) {
                    val w = 3.dp.toPx()
                    drawArc(
                        Color.White, startAngle = -60f, sweepAngle = 300f, useCenter = false,
                        style = Stroke(width = w, cap = StrokeCap.Round)
                    )
                    drawLine(
                        Color.White, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height / 2),
                        strokeWidth = w, cap = StrokeCap.Round
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                RemoteBtn(Modifier.size(32.dp), shape = CircleShape, onClick = { vm.key(KeyEvent.KEYCODE_CAPTIONS) }) {
                    Lbl("CC", 9.sp)
                }
                RemoteBtn(Modifier.size(32.dp), shape = CircleShape, onClick = { vm.key(KeyEvent.KEYCODE_SETTINGS) }) {
                    Lbl("SET", 8.sp)
                }
            }
        }

        // ----- numbers
        KeyRow(vm, listOf("1" to KeyEvent.KEYCODE_1, "2" to KeyEvent.KEYCODE_2, "3" to KeyEvent.KEYCODE_3), 15.sp, 34.dp)
        KeyRow(vm, listOf("4" to KeyEvent.KEYCODE_4, "5" to KeyEvent.KEYCODE_5, "6" to KeyEvent.KEYCODE_6), 15.sp, 34.dp)
        KeyRow(vm, listOf("7" to KeyEvent.KEYCODE_7, "8" to KeyEvent.KEYCODE_8, "9" to KeyEvent.KEYCODE_9), 15.sp, 34.dp)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            RemoteBtn(Modifier.weight(1f).height(34.dp), onClick = { vm.key(KeyEvent.KEYCODE_TV_AUDIO_DESCRIPTION) }) { Lbl("AD", 10.sp) }
            RemoteBtn(Modifier.weight(1f).height(34.dp), onClick = { vm.key(KeyEvent.KEYCODE_0) }) { Lbl("0", 15.sp) }
            RemoteBtn(Modifier.weight(1f).height(34.dp), onClick = { vm.key(KeyEvent.KEYCODE_GUIDE) }) { Lbl("GUIDE", 9.sp) }
        }

        // ----- media / teletext rows
        KeyRow(
            vm,
            listOf(
                "◀◀\nREVEAL" to KeyEvent.KEYCODE_MEDIA_REWIND,
                "▶\nINDEX" to KeyEvent.KEYCODE_MEDIA_PLAY,
                "▶▶\nHOLD" to KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            ),
            8.sp, 38.dp
        )
        KeyRow(
            vm,
            listOf(
                "EXIT" to KeyEvent.KEYCODE_ESCAPE,
                "❚❚" to KeyEvent.KEYCODE_MEDIA_PAUSE,
                "CH LIST" to KeyEvent.KEYCODE_TV_CONTENTS_MENU
            )
        )
        KeyRow(
            vm,
            listOf(
                "INFO" to KeyEvent.KEYCODE_INFO,
                "■" to KeyEvent.KEYCODE_MEDIA_STOP,
                "MENU" to KeyEvent.KEYCODE_MENU
            )
        )

        // ----- YouTube / Netflix / mic
        RemoteBtn(
            Modifier.fillMaxWidth().height(36.dp),
            onClick = { vm.openLink("https://www.youtube.com") }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Lbl("▶ ", 12.sp, Color(0xFFFF1A1A))
                Lbl("YouTube", 14.sp, Color.White)
            }
        }
        RemoteBtn(
            Modifier.fillMaxWidth().height(36.dp),
            color = Color(0xFFEDEDED),
            onClick = { vm.openLink("https://www.netflix.com/title") }
        ) { Lbl("NETFLIX", 17.sp, Color(0xFFE50914)) }
        RemoteBtn(
            Modifier.width(84.dp).height(26.dp),
            shape = RoundedCornerShape(13.dp), color = Color(0xFFE8E8E8),
            onClick = { vm.key(KeyEvent.KEYCODE_VOICE_ASSIST) }
        ) { Lbl("🎤", 14.sp) }

        // ----- back / home
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RemoteBtn(Modifier.size(42.dp), shape = CircleShape, onClick = { vm.key(KeyEvent.KEYCODE_BACK) }) { Lbl("BACK", 8.sp) }
            RemoteBtn(Modifier.size(42.dp), shape = CircleShape, onClick = { vm.key(KeyEvent.KEYCODE_HOME) }) { Lbl("HOME", 8.sp) }
        }

        // ----- D-pad
        Box(
            Modifier
                .size(210.dp)
                .clip(CircleShape)
                .background(Color(0xFF0C0D0E))
                .border(2.dp, Color(0xFF45474C), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            RemoteBtn(
                Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(70.dp, 56.dp),
                color = Color.Transparent, repeat = true, onClick = { vm.key(KeyEvent.KEYCODE_DPAD_UP) }
            ) { Lbl("▲", 18.sp, Color.White) }
            RemoteBtn(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).size(70.dp, 56.dp),
                color = Color.Transparent, repeat = true, onClick = { vm.key(KeyEvent.KEYCODE_DPAD_DOWN) }
            ) { Lbl("▼", 18.sp, Color.White) }
            RemoteBtn(
                Modifier.align(Alignment.CenterStart).padding(start = 6.dp).size(56.dp, 70.dp),
                color = Color.Transparent, repeat = true, onClick = { vm.key(KeyEvent.KEYCODE_DPAD_LEFT) }
            ) { Lbl("◀", 18.sp, Color.White) }
            RemoteBtn(
                Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).size(56.dp, 70.dp),
                color = Color.Transparent, repeat = true, onClick = { vm.key(KeyEvent.KEYCODE_DPAD_RIGHT) }
            ) { Lbl("▶", 18.sp, Color.White) }
            RemoteBtn(
                Modifier.size(84.dp).border(2.dp, Color(0xFF45474C), CircleShape),
                shape = CircleShape, color = Color(0xFF17181A),
                onClick = { vm.key(KeyEvent.KEYCODE_DPAD_CENTER) }
            ) { Lbl("OK", 18.sp, Color.White) }
        }

        // ----- VOL / SOURCE+MUTE / CH
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Pill("+", "VOL", "−",
                onUp = { vm.key(KeyEvent.KEYCODE_VOLUME_UP) },
                onDown = { vm.key(KeyEvent.KEYCODE_VOLUME_DOWN) })
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                RemoteBtn(Modifier.size(58.dp, 30.dp), onClick = { vm.key(KeyEvent.KEYCODE_TV_INPUT) }) { Lbl("SOURCE", 8.sp) }
                RemoteBtn(Modifier.size(40.dp), shape = CircleShape, onClick = { vm.key(KeyEvent.KEYCODE_VOLUME_MUTE) }) { Lbl("🔇", 15.sp) }
            }
            Pill("▲", "CH", "▼",
                onUp = { vm.key(KeyEvent.KEYCODE_CHANNEL_UP) },
                onDown = { vm.key(KeyEvent.KEYCODE_CHANNEL_DOWN) })
        }

        // ----- color keys
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ColorKey(vm, "R", Color(0xFFD32F2F), KeyEvent.KEYCODE_PROG_RED)
            ColorKey(vm, "G", Color(0xFF2E7D32), KeyEvent.KEYCODE_PROG_GREEN)
            ColorKey(vm, "Y", Color(0xFFF9A825), KeyEvent.KEYCODE_PROG_YELLOW)
            ColorKey(vm, "B", Color(0xFF1E88E5), KeyEvent.KEYCODE_PROG_BLUE)
        }
    }
}

@Composable
private fun ColorKey(vm: RemoteViewModel, letter: String, color: Color, code: Int) {
    RemoteBtn(Modifier.size(28.dp), shape = CircleShape, color = color, onClick = { vm.key(code) }) {
        Lbl(letter, 9.sp, Color.White)
    }
}
