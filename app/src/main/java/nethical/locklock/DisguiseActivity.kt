package nethical.locklock

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import nethical.locklock.ui.theme.LockLockTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign

class VaultActivity : MainActivity()

fun setDisguise(context: Context, mode: String) {
    val pm = context.packageManager
    val all = mapOf(
        "none" to "nethical.locklock.MainActivity",
        "calculator" to "nethical.locklock.DisguiseCalculator",
        "notes" to "nethical.locklock.DisguiseNotes",
        "clock" to "nethical.locklock.DisguiseClock"
    )
    all.forEach { (key, cls) ->
        pm.setComponentEnabledSetting(
            ComponentName(context.packageName, cls),
            if (key == mode)
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }
}

class DisguiseActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = intent.component?.className ?: ""
        setContent {
            LockLockTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    when {
                        mode.endsWith("DisguiseNotes") -> NotesScreen()
                        mode.endsWith("DisguiseClock") -> ClockScreen()
                        else -> CalculatorScreen()
                    }
                }
            }
        }
    }
}

@Composable
fun openVault(): () -> Unit {
    val context = LocalContext.current
    return {
        context.startActivity(Intent(context, VaultActivity::class.java))
        (context as? ComponentActivity)?.finish()
    }
}

fun savedPin(context: Context): String =
    context.getSharedPreferences("pin", Context.MODE_PRIVATE)
        .getString("pin", "0000") ?: "0000"

@Composable
fun CalculatorScreen() {
    val context = LocalContext.current
    val open = openVault()
    var display by remember { mutableStateOf("0") }
    var acc by remember { mutableStateOf<Double?>(null) }
    var op by remember { mutableStateOf<String?>(null) }
    var fresh by remember { mutableStateOf(true) }

    fun fmt(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

    fun compute(): Double {
        val a = acc ?: return display.toDoubleOrNull() ?: 0.0
        val b = display.toDoubleOrNull() ?: 0.0
        return when (op) {
            "+" -> a + b
            "-" -> a - b
            "x" -> a * b
            "/" -> if (b == 0.0) 0.0 else a / b
            else -> b
        }
    }

    fun press(k: String) {
        when (k) {
            "AC" -> { display = "0"; acc = null; op = null; fresh = true }
            "⌫" -> display = if (display.length > 1) display.dropLast(1) else "0"
            "=" -> {
                if (display == savedPin(context)) { open(); return }
                display = fmt(compute()); acc = null; op = null; fresh = true
            }
            "+", "−", "×", "÷" -> {
                val realOp = when (k) { "×" -> "x"; "÷" -> "/"; "−" -> "-"; else -> k }
                acc = if (op != null && !fresh) compute() else display.toDoubleOrNull()
                op = realOp; fresh = true
            }
            "%" -> display = fmt((display.toDoubleOrNull() ?: 0.0) / 100)
            else -> {
                display = if (fresh || display == "0") k else display + k
                fresh = false
            }
        }
    }

    val bg = Color(0xFF0E0E0E)
    val numBg = Color(0xFF2B2B2B)
    val numTxt = Color(0xFFFFFFFF)
    val opBg = Color(0xFF0F4C81)
    val opTxt = Color(0xFFFFFFFF)
    val acBg = Color(0xFF1565C0)
    val eqBg = Color(0xFF4CAF50)

    Box(modifier = Modifier.fillMaxSize().background(bg)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 16.dp)
        ) {
            Text(
                text = display,
                color = Color.White,
                fontSize = 64.sp,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 24.dp)
            )
            Spacer(modifier = Modifier.weight(1f))

            val rows = listOf(
                listOf("AC", "()", "%", "÷"),
                listOf("7", "8", "9", "×"),
                listOf("4", "5", "6", "−"),
                listOf("1", "2", "3", "+"),
                listOf("0", ".", "⌫", "=")
            )

            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { k ->
                        val isAC = k == "AC"
                        val isOp = k in listOf("÷", "×", "−", "+")
                        val isEq = k == "="
                        val bgColor = when {
                            isAC -> acBg
                            isEq -> eqBg
                            isOp -> opBg
                            else -> numBg
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(50))
                                .background(bgColor)
                                .clickable { if (k != "()") press(k) }
                        ) {
                            Text(
                                text = k,
                                color = if (isAC || isOp || isEq) opTxt else numTxt,
                                fontSize = if (k == "AC" || k == "()") 24.sp else 28.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotesScreen() {
    val context = LocalContext.current
    val open = openVault()
    val sp = context.getSharedPreferences("disguise", Context.MODE_PRIVATE)
    var text by remember { mutableStateOf(sp.getString("note", "") ?: "") }

    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Notes", fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                if (text.trim() == savedPin(context)) open()
                else {
                    sp.edit().putString("note", text).apply()
                    Toast.makeText(context, "Saved",
                        Toast.LENGTH_SHORT).show()
                }
            }) { Text("Save") }
        }
        Spacer(modifier = Modifier.height(16.dp))
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxSize(),
            placeholder = { Text("Write a note...") }
        )
    }
}

@Composable
fun ClockScreen() {
    val context = LocalContext.current
    val open = openVault()
    var time by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var taps by remember { mutableIntStateOf(0) }
    var pin by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            val now = Date()
            time = SimpleDateFormat("HH:mm:ss",
                Locale.getDefault()).format(now)
            date = SimpleDateFormat("EEEE, d MMMM",
                Locale.getDefault()).format(now)
            delay(1000)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = time,
            fontSize = 64.sp,
            fontWeight = FontWeight.Light,
            modifier = Modifier.clickable { taps++ }
        )
        Text(text = date,
            style = MaterialTheme.typography.titleMedium)
        if (taps >= 5) {
            Spacer(modifier = Modifier.height(32.dp))
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it },
                label = { Text("Passcode") },
                visualTransformation = PasswordVisualTransformation()
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = {
                if (pin == savedPin(context)) open()
                else { pin = ""; taps = 0 }
            }) { Text("Open") }
        }
    }
}
