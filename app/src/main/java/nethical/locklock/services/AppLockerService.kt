package nethical.locklock.services

import android.R.id.input
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Context.MODE_PRIVATE
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.content.ContextCompat.getSystemService
import androidx.core.content.ContextCompat.registerReceiver
import androidx.core.content.ContextCompat.startActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nethical.locklock.AppLockActivity
import nethical.locklock.utils.getBackgroundSystemApps
import nethical.locklock.utils.getKeyboards
import java.util.Locale
import kotlin.jvm.java

const val INTENT_ACTION_APP_UNLOCKED = "nethical.locklock.UNLOCKED"
val ANTI_UNINSTALL_KEYWORDS = hashSetOf<String>("uninstall","forcestop","security","privacy","shortcut","locklocktscreen","admin","stop")
object AppLockerInfo {
    var lockedApps = hashSetOf<String>()
    var isAntiUninstallOn = false
    var autoLockMinutes = 0
    var systemPackages = hashSetOf<String>()
}


class AppLockerService : AccessibilityService() {
    private var lastPackage = ""
    private var temporarilyUnlocked = ""
    private var unlockedUntil = 0L
    private var keywordsFound = hashSetOf<String>()
    var lastBackPressTimeStamp: Long =
        SystemClock.uptimeMillis()
    private var keyboardPackages: HashSet<String> = hashSetOf()
    private var autoLockFromPrefs: Int = 0

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val openedApp = event?.packageName?.toString() ?: return

        // Auto-lock: timer starts when leaving the unlocked app
        val now = SystemClock.uptimeMillis()
        if (temporarilyUnlocked.isNotEmpty() && openedApp == temporarilyUnlocked) {
            if (unlockedUntil in 1..now) {
                temporarilyUnlocked = ""
                unlockedUntil = 0L
                lastPackage = ""
            } else {
                unlockedUntil = 0L
            }
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            && lastPackage != packageName
            && lastPackage != openedApp
            && temporarilyUnlocked.isNotEmpty()
            && openedApp != temporarilyUnlocked
        ) {
            if (AppLockerInfo.autoLockMinutes == 0) {
                temporarilyUnlocked = ""
                unlockedUntil = 0L
            } else if (unlockedUntil == 0L) {
                unlockedUntil = now + AppLockerInfo.autoLockMinutes * 60_000L
            }
        }
        if(event.packageName=="com.android.settings" && AppLockerInfo.isAntiUninstallOn){
            traverseNodesForKeywords(rootInActiveWindow)
        }

        if (lastPackage == openedApp || AppLockerInfo.systemPackages.contains(openedApp) || keyboardPackages.contains(openedApp)) return

        lastPackage = openedApp

        Log.d("AppBlockerService", "Switched to app $openedApp")
        if (AppLockerInfo.lockedApps.contains(openedApp) && temporarilyUnlocked==(openedApp)) {
            return
        }
        if (AppLockerInfo.lockedApps.contains(openedApp)) {
            val intent = Intent(this@AppLockerService, AppLockActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                putExtra("locked_package", openedApp)
            }

            startActivity(intent)

        }
    }

    override fun onInterrupt() {
        // No-op
    }
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val unlockedPackage = intent.getStringExtra("packageName") ?: return
            temporarilyUnlocked = unlockedPackage
            unlockedUntil = 0L
            AppLockerInfo.autoLockMinutes = autoLockFromPrefs

            lastPackage = packageName

            Log.d("AppBlockerService", "Unlocked $unlockedPackage")
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onServiceConnected() {
        super.onServiceConnected()
        val selectedAppsSp = getSharedPreferences("selected_apps", MODE_PRIVATE)
        val additionalInfoSp = getSharedPreferences("additional_info",Context.MODE_PRIVATE)

        AppLockerInfo.lockedApps = selectedAppsSp.getStringSet("selected_apps",emptySet<String>())?.toHashSet() ?: hashSetOf()
        AppLockerInfo.isAntiUninstallOn = additionalInfoSp.getBoolean("is_anti_uninstall",false)
        AppLockerInfo.autoLockMinutes = additionalInfoSp.getInt("auto_lock_minutes",0)
        
        val filter = IntentFilter().apply {
            addAction(INTENT_ACTION_APP_UNLOCKED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(unlockReceiver, filter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(unlockReceiver, filter)
        }
        CoroutineScope(Dispatchers.IO).launch {
            val systemApps = getBackgroundSystemApps(this@AppLockerService)
            AppLockerInfo.systemPackages = systemApps.map { it.packageName }.toHashSet()
            val kbs = getKeyboards(this@AppLockerService)
            keyboardPackages.addAll(kbs)
            AppLockerInfo.systemPackages.addAll(kbs)
            autoLockFromPrefs = additionalInfoSp.getInt("auto_lock_minutes", 0)
        }

    }
    override fun onDestroy() {
        unregisterReceiver(unlockReceiver)
        super.onDestroy()
    }

    fun traverseNodesForKeywords(
        node: AccessibilityNodeInfo?
    ) {
        if (node == null) {
            return
        }
        if (node.className != null && node.className == "android.widget.TextView") {
            val nodeText = node.text
            if (nodeText != null) {
                val editTextContent = nodeText.toString().lowercase(Locale.getDefault()).cleanText()
                Log.d("content",editTextContent)
                ANTI_UNINSTALL_KEYWORDS.forEachIndexed { i, word ->
                    if (editTextContent.contains(word)) {
                        keywordsFound.add(word)
                        Log.d("AntiUninstall","Found a Blocked Word:  $word")
                        if(editTextContent.contains("locklock")){

                            pressHome()
                            keywordsFound.clear()
                            return
                        }
                    }
                    if(i==ANTI_UNINSTALL_KEYWORDS.size-1) keywordsFound.clear()
                }
            }
        }

        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            traverseNodesForKeywords(childNode)
        }
    }

    fun pressHome() {
        if (isDelayOver(lastBackPressTimeStamp,1000)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            lastBackPressTimeStamp = SystemClock.uptimeMillis()
        }
    }
}



fun isDelayOver(lastTimestamp: Long, delay: Int): Boolean {
    val currentTime = SystemClock.uptimeMillis().toFloat()
    return currentTime - lastTimestamp > delay
}
fun String.cleanText():String {
    return replace(Regex("[^A-Za-z0-9]"), "")
}