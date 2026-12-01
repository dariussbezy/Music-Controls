package dev.dariuss.musicbridge

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Huawei and Honor close background apps unless they are set to be managed manually. */
private val HUAWEI = Build.MANUFACTURER.lowercase().let { it.contains("huawei") || it.contains("honor") }

/** Their app launch screens, newest first; the names differ between EMUI, MagicOS and older versions. */
private val HUAWEI_SCREENS = listOf(
    "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
    "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
    "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
)

private const val NIGHT = 0xFF0C1530.toInt()
private const val CARD = 0xFF16214A.toInt()
private const val LINE = 0x2E9FBAFF
private const val INK = 0xFFE9EEFF.toInt()
private const val INK_2 = 0xFFBCC6E8.toInt()
private const val MUTE = 0xFF8794BF.toInt()
private const val MOON = 0xFFA3BDFF.toInt()
private const val ON_MOON = 0xFF0B1430.toInt()
private const val OK = 0xFF67D8A8.toInt()
private const val WARN = 0xFFF3C771.toInt()

/** The setup screen: each step says whether it is done and opens the setting it needs. */
class MainActivity : Activity() {
    private lateinit var content: LinearLayout
    private val dp get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = NIGHT
        window.navigationBarColor = NIGHT
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(28), px(20), px(32))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(NIGHT)
            isFillViewport = true
            addView(content)
            // Android 15 draws apps under the status and navigation bars: keep the content clear of them.
            setOnApplyWindowInsetsListener { view, insets ->
                @Suppress("DEPRECATION")
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        })

        // Shown once on Huawei and Honor; the step below opens it again.
        val prefs = getSharedPreferences("setup", MODE_PRIVATE)
        if (HUAWEI && !prefs.getBoolean("huaweiShown", false)) {
            prefs.edit().putBoolean("huaweiShown", true).apply()
            showHuaweiSetup()
        }
    }

    override fun onResume() {
        super.onResume()
        val access = hasAccess()
        if (access) {
            val listener = MediaListener.instance
            if (listener != null) listener.refresh()
            // Granted but not bound, for example after the phone closed the app: ask Android to bind it again.
            else runCatching {
                NotificationListenerService.requestRebind(ComponentName(this, MediaListener::class.java))
            }
        }
        render(access)
    }

    private fun render(access: Boolean) {
        content.removeAllViews()
        content.addView(header())
        if (Updates.available(this)) content.addView(updateBanner())

        content.addView(label("Setup"))
        content.addView(
            step(
                1,
                "Allow notification access",
                if (access) {
                    "Done. Music Controls can see what your music apps are playing. It never reads, keeps or sends your notifications."
                } else {
                    "Lets Music Controls see what your music apps are playing. Turn on Music Controls in the list that opens."
                },
                access,
                if (access) null else "Open notification access" to {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                },
            ),
        )
        if (!access && Build.VERSION.SDK_INT >= 33) content.addView(restrictedHelp())

        val battery = ignoresBattery()
        content.addView(
            step(
                2,
                "Keep it running",
                if (battery) {
                    "Done. Android will not close Music Controls in the background."
                } else {
                    "Without this, Android can close the app and the player in Discord stops updating. It uses no battery while nothing plays."
                },
                battery,
                if (battery) null else "Allow" to { askBattery() },
            ),
        )
        if (HUAWEI) {
            content.addView(
                step(null, "Huawei and Honor", "These phones also need App launch set to manual.", null, "Show how" to { showHuaweiSetup() }),
            )
        }

        val discord = getSharedPreferences("setup", MODE_PRIVATE).getBoolean("discordSeen", false)
        content.addView(
            step(
                3,
                "Open Discord",
                if (discord) {
                    "Done. The Music Controls plugin found this app."
                } else {
                    "Install the Music Controls plugin in Valenced, then open Discord once so it finds this app."
                },
                discord,
                if (discord) null else "Open Discord" to { openDiscord() },
            ),
        )

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            content.addView(
                step(
                    null,
                    "Update notifications",
                    "Optional. Get a notification when a new version of this app is out.",
                    null,
                    "Turn on" to { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1) },
                ),
            )
        }

        if (access) content.addView(nowPlaying())
        content.addView(footer())
    }

    /* ---------- pieces ---------- */

    private fun header() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, 0, px(20))
        addView(TextView(context).apply {
            text = "♪"
            textSize = 26f
            setTextColor(ON_MOON)
            gravity = Gravity.CENTER
            background = round(MOON, 16f)
            layoutParams = LinearLayout.LayoutParams(px(52), px(52)).apply { bottomMargin = px(14) }
        })
        addView(text("Music Controls", 28f, INK, bold = true))
        addView(
            text(
                "Shows what YouTube Music, SoundCloud and other players are playing in the Music Controls player in Discord, and lets its buttons control them. Spotify works without this app.",
                15f,
                INK_2,
            ).apply { setPadding(0, px(6), 0, 0) },
        )
    }

    private fun updateBanner() = card(MOON).apply {
        addView(text("A new version is out", 17f, ON_MOON, bold = true))
        addView(text("Download it, then open the file to install it over this one. Your setup is kept.", 14f, ON_MOON).apply { setPadding(0, px(4), 0, px(12)) })
        addView(button("Download update", filled = false, dark = true) { Updates.download(this@MainActivity) })
    }

    private fun restrictedHelp() = card(CARD, outlined = true).apply {
        addView(text("Music Controls is greyed out?", 15f, WARN, bold = true))
        addView(
            text(
                "Android blocks this setting for apps installed from a file. Try to turn it on once, then open App info, tap ⋮ in the top right corner and choose Allow restricted settings. Come back and turn it on.",
                14f,
                INK_2,
            ).apply { setPadding(0, px(4), 0, px(12)) },
        )
        addView(button("Open App info", filled = false) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
    }

    private fun step(number: Int?, title: String, body: String, done: Boolean?, action: Pair<String, () -> Unit>?) =
        card(CARD, outlined = true).apply {
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val badgeColor = when (done) {
                true -> OK
                false -> WARN
                null -> MUTE
            }
            top.addView(TextView(context).apply {
                text = if (done == true) "✓" else number?.toString() ?: "•"
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(ON_MOON)
                gravity = Gravity.CENTER
                background = round(badgeColor, 14f)
                layoutParams = LinearLayout.LayoutParams(px(28), px(28)).apply { rightMargin = px(12) }
            })
            top.addView(text(title, 17f, INK, bold = true))
            addView(top)
            addView(text(body, 14f, INK_2).apply { setPadding(px(40), px(6), 0, if (action != null) px(12) else 0) })
            if (action != null) {
                addView(button(action.first, filled = done == false) { action.second() }.apply {
                    (layoutParams as LinearLayout.LayoutParams).leftMargin = px(40)
                })
            }
        }

    private fun nowPlaying() = card(CARD, outlined = true).apply {
        addView(text("Now playing", 13f, MUTE, bold = true))
        val playing = MediaListener.instance?.nowPlaying()
        addView(
            text(
                playing?.let { (app, song) -> if (song != null) "$song\nin $app" else app } ?: "Nothing right now. Play a song and it shows up in Discord.",
                15f,
                INK,
            ).apply { setPadding(0, px(6), 0, 0) },
        )
    }

    @SuppressLint("SetTextI18n")
    private fun footer() = text(
        "Version ${runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"}. No internet access: updates are checked by the plugin in Discord.",
        12f,
        MUTE,
    ).apply {
        gravity = Gravity.CENTER
        setPadding(0, px(20), 0, 0)
    }

    private fun label(value: String) = text(value, 13f, MUTE, bold = true).apply { setPadding(px(4), px(8), 0, px(8)) }

    private fun card(color: Int, outlined: Boolean = false) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(16), px(16), px(16), px(16))
        background = round(color, 20f).apply { if (outlined) setStroke(px(1), LINE) }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = px(12) }
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        setLineSpacing(0f, 1.2f)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun button(label: String, filled: Boolean, dark: Boolean = false, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 15f
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(px(18), px(11), px(18), px(11))
        val fill = when {
            dark -> ON_MOON
            filled -> MOON
            else -> Color.TRANSPARENT
        }
        setTextColor(if (filled && !dark) ON_MOON else if (dark) INK else MOON)
        background = round(fill, 999f).apply { if (!filled && !dark) setStroke(px(1), MOON) }
        isClickable = true
        isFocusable = true
        foreground = getDrawable(android.R.drawable.list_selector_background)
        setOnClickListener { runCatching(onClick) }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun round(color: Int, radiusDp: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusDp * dp
    }

    private fun px(value: Int) = (value * dp).toInt()

    /* ---------- actions ---------- */

    private fun ignoresBattery() =
        getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(packageName) == true

    @SuppressLint("BatteryLife")
    private fun askBattery() {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        if (runCatching { startActivity(direct) }.isFailure) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun openDiscord() {
        val intent = listOf("app.valenced", "com.discord").firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
        if (intent != null) startActivity(intent)
    }

    private fun showHuaweiSetup() {
        AlertDialog.Builder(this)
            .setTitle("Huawei and Honor")
            .setMessage(
                "1. Open Settings > Battery > App launch. If it is not there, look in Settings > Apps > App launch.\n\n" +
                    "2. Find Music Controls, turn off Manage automatically and choose Manage manually.\n\n" +
                    "3. Turn on Auto-launch, Secondary launch and Run in background.\n\n" +
                    "On older EMUI versions, also open Settings > Advanced settings > Battery manager > Protected apps " +
                    "and turn on Music Controls. Menu names differ between versions.",
            )
            .setNegativeButton("Close", null)
            .setPositiveButton("Open settings") { _, _ -> openHuaweiLaunchSettings() }
            .show()
    }

    /** The first app launch screen this phone has, or the app's own settings page. */
    private fun openHuaweiLaunchSettings() {
        for ((pkg, cls) in HUAWEI_SCREENS) {
            val opened = runCatching {
                startActivity(Intent().setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (opened) return
        }
        runCatching {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render(hasAccess())
    }

    private fun hasAccess(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val mine = ComponentName(this, MediaListener::class.java)
        return enabled.split(':').mapNotNull(ComponentName::unflattenFromString).any { it == mine }
    }
}
