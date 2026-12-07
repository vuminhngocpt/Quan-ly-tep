package com.vuminhngoc.quanlytep.j2me

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class NokiaE72Key(
    val primaryLabel: String,
    val secondaryLabel: String? = null,
    val keyCode: Int,
    val midpGameAction: Int = 0
) {
    // Phím mềm, gọi/kết thúc, xóa
    SOFT_LEFT("Lựa chọn", null, -6),
    SOFT_RIGHT("Danh bạ", null, -7),
    CALL("Gọi", null, -10),
    END("Kết thúc", null, -11),
    CLEAR("C", null, -8),

    // Cụm điều hướng 5 chiều
    DPAD_UP("▲", null, -1, 1),
    DPAD_DOWN("▼", null, -2, 6),
    DPAD_LEFT("◀", null, -3, 2),
    DPAD_RIGHT("▶", null, -4, 5),
    DPAD_SELECT("OK", null, -5, 8),

    // Hàng số / ký tự điện thoại
    KEY_1("1", "@", '1'.code),
    KEY_2("2", "ABC", '2'.code),
    KEY_3("3", "DEF", '3'.code),
    KEY_4("4", "GHI", '4'.code),
    KEY_5("5", "JKL", '5'.code),
    KEY_6("6", "MNO", '6'.code),
    KEY_7("7", "PQRS", '7'.code),
    KEY_8("8", "TUV", '8'.code),
    KEY_9("9", "WXYZ", '9'.code),
    KEY_STAR("*", "+", '*'.code),
    KEY_0("0", "␣", '0'.code),
    KEY_POUND("#", "⇪", '#'.code),

    // Bàn phím QWERTY đặc trưng của Nokia E72
    Q("Q", "1", 'q'.code),
    W("W", "2", 'w'.code),
    E("E", "3", 'e'.code),
    R("R", "4", 'r'.code),
    T("T", "5", 't'.code),
    Y("Y", "6", 'y'.code),
    U("U", "7", 'u'.code),
    I("I", "8", 'i'.code),
    O("O", "9", 'o'.code),
    P("P", "0", 'p'.code),

    A("A", "*", 'a'.code),
    S("S", "#", 's'.code),
    D("D", "(", 'd'.code),
    F("F", ")", 'f'.code),
    G("G", "-", 'g'.code),
    H("H", "_", 'h'.code),
    J("J", "+", 'j'.code),
    K("K", "=", 'k'.code),
    L("L", "/", 'l'.code),

    Z("Z", "!", 'z'.code),
    X("X", "?", 'x'.code),
    C("C", ":", 'c'.code),
    V("V", ";", 'v'.code),
    B("B", ",", 'b'.code),
    N("N", ".", 'n'.code),
    M("M", "@", 'm'.code),

    SYM("Sym", null, -20),
    CTRL("Ctrl", null, -21),
    FN("Fn", null, -22),
    SHIFT("⇧", null, -23),
    SPACE("Space", null, ' '.code),
    ENTER("↵", null, '\n'.code);

    companion object {
        val MODIFIER_KEYS: Set<NokiaE72Key> = setOf(SYM, CTRL, FN, SHIFT)
    }
}

@Composable
fun NokiaE72KeypadOverlay(
    onKeyPress: (NokiaE72Key, useSecondary: Boolean) -> Unit,
    onKeyRelease: (NokiaE72Key, useSecondary: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var symActive by remember { mutableStateOf(false) }
    var fnActive by remember { mutableStateOf(false) }
    var shiftActive by remember { mutableStateOf(false) }

    val latestOnKeyPress by rememberUpdatedState(onKeyPress)
    val latestOnKeyRelease by rememberUpdatedState(onKeyRelease)

    val secondaryMode = symActive || fnActive

    val handleKeyDown: (NokiaE72Key, Boolean) -> Unit = { key, latchedSecondary ->
        when (key) {
            NokiaE72Key.SYM -> symActive = !symActive
            NokiaE72Key.FN -> fnActive = !fnActive
            NokiaE72Key.SHIFT -> shiftActive = !shiftActive
            else -> {
                latestOnKeyPress(key, latchedSecondary)
                if (symActive) symActive = false
                if (fnActive) fnActive = false
                if (shiftActive) shiftActive = false
            }
        }
    }

    val handleKeyUp: (NokiaE72Key, Boolean) -> Unit = { key, latchedSecondary ->
        if (key !in NokiaE72Key.MODIFIER_KEYS) {
            latestOnKeyRelease(key, latchedSecondary)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF14171C), RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .border(1.dp, Color(0xFF2B313C), RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Cụm phím mềm trái/phải, Gọi/Kết thúc, D-Pad trung tâm, C và Enter
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    E72KeyButton(
                        key = NokiaE72Key.SOFT_LEFT,
                        secondaryMode = false,
                        accentColor = Color(0xFF232A34),
                        onDown = handleKeyDown,
                        onUp = handleKeyUp,
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    )
                    E72KeyButton(
                        key = NokiaE72Key.SOFT_RIGHT,
                        secondaryMode = false,
                        accentColor = Color(0xFF232A34),
                        onDown = handleKeyDown,
                        onUp = handleKeyUp,
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    E72KeyButton(
                        key = NokiaE72Key.CALL,
                        secondaryMode = false,
                        accentColor = Color(0xFF163B24),
                        labelColor = Color(0xFF4ADE80),
                        onDown = handleKeyDown,
                        onUp = handleKeyUp,
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    )
                    E72KeyButton(
                        key = NokiaE72Key.END,
                        secondaryMode = false,
                        accentColor = Color(0xFF3E181C),
                        labelColor = Color(0xFFF87171),
                        onDown = handleKeyDown,
                        onUp = handleKeyUp,
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1F242D))
                    .border(1.5.dp, Color(0xFF475569), CircleShape)
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                E72KeyButton(
                    key = NokiaE72Key.DPAD_UP,
                    secondaryMode = false,
                    accentColor = Color.Transparent,
                    repeatable = true,
                    onDown = handleKeyDown,
                    onUp = handleKeyUp,
                    modifier = Modifier.size(34.dp, 26.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    E72KeyButton(
                        key = NokiaE72Key.DPAD_LEFT,
                        secondaryMode = false,
                        accentColor = Color.Transparent,
                        repeatable = true,
                        onDown = handleKeyDown,
                        onUp = handleKeyUp,
                        modifier = Modifier.size(26.dp, 30.dp)
                    )
                    E72KeyButton(
                        key = NokiaE72Key.DPAD_SELECT,
                        secondaryMode = false,
                        accentColor = Color(0xFF2563EB),
                        labelColor = Color.White,
                        onDown = handleKeyDown,
                        onUp = handleKeyUp,
                        modifier = Modifier.size(30.dp, 30.dp)
                    )
                    E72KeyButton(
                        key = NokiaE72Key.DPAD_RIGHT,
                        secondaryMode = false,
                        accentColor = Color.Transparent,
                        repeatable = true,
                        onDown = handleKeyDown,
                        onUp = handleKeyUp,
                        modifier = Modifier.size(26.dp, 30.dp)
                    )
                }
                E72KeyButton(
                    key = NokiaE72Key.DPAD_DOWN,
                    secondaryMode = false,
                    accentColor = Color.Transparent,
                    repeatable = true,
                    onDown = handleKeyDown,
                    onUp = handleKeyUp,
                    modifier = Modifier.size(34.dp, 26.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(0.7f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                E72KeyButton(
                    key = NokiaE72Key.CLEAR,
                    secondaryMode = false,
                    accentColor = Color(0xFF282E3A),
                    repeatable = true,
                    onDown = handleKeyDown,
                    onUp = handleKeyUp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                )
                E72KeyButton(
                    key = NokiaE72Key.ENTER,
                    secondaryMode = false,
                    accentColor = Color(0xFF1E3A5F),
                    onDown = handleKeyDown,
                    onUp = handleKeyUp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                )
            }
        }

        // Hàng QWERTY 1: Q W E R T Y U I O P
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                NokiaE72Key.Q, NokiaE72Key.W, NokiaE72Key.E, NokiaE72Key.R, NokiaE72Key.T,
                NokiaE72Key.Y, NokiaE72Key.U, NokiaE72Key.I, NokiaE72Key.O, NokiaE72Key.P
            ).forEach { k ->
                E72KeyButton(
                    key = k,
                    secondaryMode = secondaryMode,
                    upperCase = shiftActive,
                    onDown = handleKeyDown,
                    onUp = handleKeyUp,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                )
            }
        }

        // Hàng QWERTY 2: A S D F G H J K L
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                NokiaE72Key.A, NokiaE72Key.S, NokiaE72Key.D, NokiaE72Key.F, NokiaE72Key.G,
                NokiaE72Key.H, NokiaE72Key.J, NokiaE72Key.K, NokiaE72Key.L
            ).forEach { k ->
                E72KeyButton(
                    key = k,
                    secondaryMode = secondaryMode,
                    upperCase = shiftActive,
                    onDown = handleKeyDown,
                    onUp = handleKeyUp,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                )
            }
        }

        // Hàng QWERTY 3: Shift + Z X C V B N M + Sym
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            E72KeyButton(
                key = NokiaE72Key.SHIFT,
                secondaryMode = false,
                activeToggle = shiftActive,
                onDown = handleKeyDown,
                onUp = handleKeyUp,
                modifier = Modifier
                    .weight(1.2f)
                    .height(38.dp)
            )
            listOf(
                NokiaE72Key.Z, NokiaE72Key.X, NokiaE72Key.C, NokiaE72Key.V,
                NokiaE72Key.B, NokiaE72Key.N, NokiaE72Key.M
            ).forEach { k ->
                E72KeyButton(
                    key = k,
                    secondaryMode = secondaryMode,
                    upperCase = shiftActive,
                    onDown = handleKeyDown,
                    onUp = handleKeyUp,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                )
            }
            E72KeyButton(
                key = NokiaE72Key.SYM,
                secondaryMode = false,
                activeToggle = symActive,
                onDown = handleKeyDown,
                onUp = handleKeyUp,
                modifier = Modifier
                    .weight(1.2f)
                    .height(38.dp)
            )
        }

        // Hàng dưới: Fn + Space + 0 + * + #
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            E72KeyButton(
                key = NokiaE72Key.FN,
                secondaryMode = false,
                activeToggle = fnActive,
                onDown = handleKeyDown,
                onUp = handleKeyUp,
                modifier = Modifier
                    .weight(1.2f)
                    .height(36.dp)
            )
            E72KeyButton(
                key = NokiaE72Key.SPACE,
                secondaryMode = false,
                repeatable = true,
                onDown = handleKeyDown,
                onUp = handleKeyUp,
                modifier = Modifier
                    .weight(3.5f)
                    .height(36.dp)
            )
            listOf(NokiaE72Key.KEY_0, NokiaE72Key.KEY_STAR, NokiaE72Key.KEY_POUND).forEach { k ->
                E72KeyButton(
                    key = k,
                    secondaryMode = secondaryMode,
                    onDown = handleKeyDown,
                    onUp = handleKeyUp,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                )
            }
        }
    }
}

@Composable
private fun E72KeyButton(
    key: NokiaE72Key,
    secondaryMode: Boolean,
    upperCase: Boolean = false,
    activeToggle: Boolean = false,
    accentColor: Color = Color(0xFF222731),
    labelColor: Color = Color(0xFFE5E7EB),
    repeatable: Boolean = false,
    onDown: (NokiaE72Key, Boolean) -> Unit,
    onUp: (NokiaE72Key, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val latestOnDown by rememberUpdatedState(onDown)
    val latestOnUp by rememberUpdatedState(onUp)

    val baseLabel = if (upperCase && key.primaryLabel.length == 1 && key.primaryLabel.first().isLetter()) {
        key.primaryLabel.uppercase(Locale.ROOT)
    } else {
        key.primaryLabel
    }

    val bg = when {
        pressed -> Color(0xFF3B82F6)
        activeToggle -> Color(0xFF1D4ED8)
        else -> accentColor
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .border(
                width = 0.8.dp,
                color = if (pressed || activeToggle) Color(0xFF93C5FD) else Color(0xFF374151),
                shape = RoundedCornerShape(7.dp)
            )
            .pointerInput(key, secondaryMode, repeatable) {
                detectTapGestures(
                    onPress = {
                        val latchedSecondary = secondaryMode
                        var downDispatched = false
                        pressed = true
                        latestOnDown(key, latchedSecondary)
                        downDispatched = true

                        val repeatJob = if (repeatable) {
                            coroutineScope.launch {
                                delay(360L)
                                while (pressed) {
                                    latestOnDown(key, latchedSecondary)
                                    delay(95L)
                                }
                            }
                        } else {
                            null
                        }
                        try {
                            awaitRelease()
                        } finally {
                            repeatJob?.cancel()
                            pressed = false
                            if (downDispatched) {
                                latestOnUp(key, latchedSecondary)
                            }
                        }
                    }
                )
            }
            .padding(horizontal = 3.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        if (key.secondaryLabel != null) {
            Text(
                text = key.secondaryLabel,
                fontSize = 8.sp,
                lineHeight = 8.sp,
                color = if (secondaryMode) Color(0xFF93C5FD) else Color(0xFF9CA3AF),
                modifier = Modifier.align(Alignment.TopEnd)
            )
        }
        Text(
            text = baseLabel,
            fontSize = if (baseLabel.length > 3) 9.sp else 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (pressed) Color.White else labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall
        )
    }
}
