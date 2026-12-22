package com.g3rww.glucoface.ui

import android.widget.EditText
import android.widget.HorizontalScrollView
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.CompoundButton
import kotlin.math.abs
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewAnimationUtils
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.g3rww.glucoface.shared.i18n.I18n
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.AppTheme
import com.g3rww.glucoface.widget.GlucoseWidget
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.GlucoseHistory
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.NightscoutClient
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.source.NightscoutPoller
import com.g3rww.glucoface.source.ReadingPipeline
import com.g3rww.glucoface.source.XDripWebService
import com.g3rww.glucoface.sync.WearSync
import com.g3rww.glucoface.update.PhoneUpdater
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.math.hypot

/**
 * The phone app: four tabs (Home, Face, Alerts, Data) under a dotted nav bar, plus the Vibration
 * screen pushed from Alerts. Tabs open with a circle reveal from the tapped tab and their cards
 * come in one after another; the pushed screen slides in from the right and back slides it out.
 * With Android's "Remove animations" on, everything switches at once.
 */
open class MainActivity : AppCompatActivity() {

    lateinit var ui: Ui
    lateinit var store: PrefsStore

    private lateinit var pagesFrame: FrameLayout
    private lateinit var overlayFrame: FrameLayout
    private lateinit var nav: LinearLayout
    private val tabViews = mutableListOf<TabView>()
    private val pages = arrayOfNulls<Page>(5)
    private var current = -1
    private var reveal: Animator? = null
    private var slide: Animator? = null
    private var overlay: Page? = null
    private var awaitingResult = false
    private var insetTop = 0
    private var insetBottom = 0

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = closeOverlay()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        store = PrefsStore(this)
        // Theme first (App → Theme): colours and the Material dialogs' look. Auto follows the
        // phone's dark mode; Android recreates the screen when that changes.
        store.settings().let { Pal.apply(this, it.theme, it.zoneColors) }
        setTheme(when (Pal.theme) {
            AppTheme.DAWN -> R.style.Theme_GlucoFace_Dawn
            AppTheme.ORRERY_BLACK -> R.style.Theme_GlucoFace_OrreryBlack
            AppTheme.ORRERY_WHITE -> R.style.Theme_GlucoFace_OrreryWhite
            AppTheme.SIMPLE_DARK -> R.style.Theme_GlucoFace_SimpleDark
            AppTheme.SIMPLE_LIGHT -> R.style.Theme_GlucoFace_SimpleLight
            else -> R.style.Theme_GlucoFace
        })
        super.onCreate(savedInstanceState)
        // Language picked in the app (App → Language); null follows the phone.
        I18n.override = AppCompatDelegate.getApplicationLocales()[0]?.language
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = Pal.light
            isAppearanceLightNavigationBars = Pal.light
        }
        ui = Ui(this)

        val root = FrameLayout(this).apply { setBackgroundColor(Pal.BG) }
        root.addView(StarfieldView(this), FrameLayout.LayoutParams(MATCH, MATCH))
        pagesFrame = SwipeFrame()
        root.addView(pagesFrame, FrameLayout.LayoutParams(MATCH, MATCH))
        // Pushed screens cover the pages but not the nav bar.
        overlayFrame = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Pal.BG)
            addView(StarfieldView(this@MainActivity), FrameLayout.LayoutParams(MATCH, MATCH))
        }
        root.addView(overlayFrame, FrameLayout.LayoutParams(MATCH, MATCH))
        // Opaque strip behind the status bar: scrolled text (e.g. the LOW / HIGH labels on Data)
        // ran under the clock and icons.
        val statusScrim = View(this).apply { setBackgroundColor(Pal.BG) }
        root.addView(statusScrim, FrameLayout.LayoutParams(MATCH, 0, Gravity.TOP))
        nav = buildNav()
        root.addView(nav, FrameLayout.LayoutParams(MATCH, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            insetTop = bars.top
            insetBottom = bars.bottom
            statusScrim.layoutParams = statusScrim.layoutParams.apply { height = insetTop }
            nav.setPadding(0, 0, 0, insetBottom)
            pages.forEach { it?.applyInsets(insetTop, navHeight()) }
            overlay?.applyInsets(insetTop, navHeight())
            insets
        }
        onBackPressedDispatcher.addCallback(this, back)
        // Build every tab now: pages register file pickers, which Android allows only in onCreate.
        for (i in pages.indices) page(i)

        val start = savedInstanceState?.getInt(STATE_TAB) ?: intent.getIntExtra(EXTRA_TAB, TAB_HOME)
        selectTab(start, null)

        // Opening animation on a fresh start (not after rotation, not with "Remove animations").
        if (savedInstanceState == null && ValueAnimator.areAnimatorsEnabled()) {
            lateinit var launch: LaunchView
            launch = LaunchView(this, ui) { root.removeView(launch) }
            root.addView(launch, FrameLayout.LayoutParams(MATCH, MATCH))
            launch.start()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, current)
    }

    private fun navHeight() = ui.dp(80) + insetBottom

    private fun page(index: Int): Page = pages[index] ?: when (index) {
        TAB_HOME -> HomePage(this)
        TAB_FACE -> FacePage(this)
        TAB_ALERTS -> AlertsPage(this)
        TAB_DATA -> DataPage(this)
        else -> AppPage(this)
    }.also {
        pages[index] = it
        it.applyInsets(insetTop, navHeight())
        it.root.visibility = View.GONE
        pagesFrame.addView(it.root, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    // ---- tabs ----

    /** [from] is the tapped tab (reveal centre); null switches without the reveal. */
    fun selectTab(index: Int, from: View?) {
        if (index == current) {
            pages[index]?.scrollToTop()
            return
        }
        // A switch while the last one still plays cuts that one short: at most two screens
        // (the one leaving and the one coming) are ever shown, so quick taps can't stack them.
        slide?.end()
        reveal?.end()
        reveal = null
        val old = if (current >= 0) pages[current] else null
        val next = page(index)
        current = index
        tabViews.forEachIndexed { i, t -> t.setSelected(i == index, animate = from != null) }
        pages.forEach { p -> if (p != null && p !== next && p !== old) p.root.visibility = View.GONE }
        old?.content?.let { Motion.settle(it) }

        next.root.visibility = View.VISIBLE
        next.root.bringToFront()
        next.onShow()
        old?.onHide()

        val animate = from != null && ValueAnimator.areAnimatorsEnabled() && next.root.isAttachedToWindow &&
            pagesFrame.width > 0
        if (!animate) {
            old?.root?.visibility = View.GONE
            return
        }
        val loc = IntArray(2).also { from.getLocationInWindow(it) }
        val frameLoc = IntArray(2).also { pagesFrame.getLocationInWindow(it) }
        val cx = loc[0] - frameLoc[0] + from.width / 2
        val cy = loc[1] - frameLoc[1] + from.height / 2
        val radius = hypot(pagesFrame.width.toDouble(), pagesFrame.height.toDouble()).toFloat()
        reveal = ViewAnimationUtils.createCircularReveal(next.root, cx, cy, 0f, radius).apply {
            duration = 350L
            interpolator = DecelerateInterpolator(1.4f)
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (old !== pages[current]) old?.root?.visibility = View.GONE
                    if (reveal === animation) reveal = null
                }
            })
            start()
        }
        Motion.staggerIn(next.content, stepMs = 60L)
    }

    /**
     * Swipes between the tabs (design "Swipe between tabs"): the page and its neighbour follow the
     * finger; letting go past a third of the width, or a flick, switches, anything else slides
     * back. Rows that scroll sideways and switches keep their own drag; dials ask for it.
     */
    private inner class SwipeFrame : FrameLayout(this@MainActivity) {
        private val slop = ViewConfiguration.get(context).scaledPagingTouchSlop
        private var velocity: VelocityTracker? = null
        private var downX = 0f
        private var downY = 0f
        private var allowed = false
        private var dragging = false
        private var next = -1

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                velocity?.recycle()
                velocity = VelocityTracker.obtain()
            }
            velocity?.addMovement(e) // from the first touch, so a quick flick counts in full
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    slide?.end()
                    downX = e.x
                    downY = e.y
                    dragging = false
                    allowed = this@MainActivity.overlay == null && !ownsSideways(this, e.x, e.y)
                }
                MotionEvent.ACTION_MOVE -> if (allowed && !dragging) {
                    val dx = e.x - downX
                    val dy = e.y - downY
                    if (abs(dy) > slop && abs(dy) > abs(dx)) allowed = false // scrolling
                    else if (abs(dx) > slop && abs(dx) > 1.5f * abs(dy)) start(e)
                }
            }
            return dragging
        }

        private fun start(e: MotionEvent) {
            dragging = true
            downX += if (e.x > downX) slop else -slop // the page starts without a jump
            reveal?.end()
            pages[current]?.content?.let { Motion.settle(it) }
            follow(e.x - downX)
        }

        @SuppressLint("ClickableViewAccessibility") // no click here: the tabs do the same by tap
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (!dragging) return false
            velocity?.addMovement(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> follow(e.x - downX)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release(e)
            }
            return true
        }

        private fun follow(dx: Float) {
            val index = when {
                dx < 0 -> current + 1
                dx > 0 -> current - 1
                else -> next
            }
            if (index != next) {
                leave(next)
                next = if (index in pages.indices) index else -1
                if (next >= 0) page(next).let { it.root.visibility = View.VISIBLE; it.onShow() }
            }
            // At Home and App there is nothing further: the page stays.
            val x = if (next >= 0) dx.coerceIn(-width.toFloat(), width.toFloat()) else 0f
            place(x)
        }

        private fun place(x: Float) {
            pages[current]?.root?.translationX = x
            if (next >= 0) pages[next]?.root?.translationX = x + if (next > current) width else -width
        }

        private fun leave(index: Int) {
            if (index < 0) return
            pages[index]?.let {
                it.root.visibility = View.GONE
                it.root.translationX = 0f
                it.onHide()
            }
        }

        private fun release(e: MotionEvent) {
            // A quick flick can end well past the last move the page followed.
            if (e.actionMasked == MotionEvent.ACTION_UP) follow(e.x - downX)
            dragging = false
            val v = velocity?.run { computeCurrentVelocity(1000); xVelocity } ?: 0f
            velocity?.recycle()
            velocity = null
            if (next < 0) return place(0f)
            val x = pages[current]?.root?.translationX ?: 0f
            val towards = if (next > current) -1 else 1
            val flick = abs(v) > ui.dpf(FLICK_DP)
            val go = e.actionMasked == MotionEvent.ACTION_UP &&
                if (flick) v * towards > 0 else abs(x) > width / 3f
            val end = if (go) towards * width.toFloat() else 0f
            val done = { finish(go) }
            if (!ValueAnimator.areAnimatorsEnabled()) return done()
            slide = ValueAnimator.ofFloat(x, end).apply {
                duration = 220L
                interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener { place(it.animatedValue as Float) }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) { slide = null; done() }
                })
                start()
            }
        }

        private fun finish(go: Boolean) {
            val old = current
            val target = next
            next = -1
            pages[old]?.root?.translationX = 0f
            if (!go) return leave(target)
            current = target
            pages[target]?.root?.translationX = 0f
            leave(old)
            tabViews.forEachIndexed { i, t -> t.setSelected(i == target, animate = true) }
        }

        /** True when the finger is on something that moves sideways itself. */
        private fun ownsSideways(group: ViewGroup, x: Float, y: Float): Boolean {
            for (i in group.childCount - 1 downTo 0) {
                val v = group.getChildAt(i)
                val cx = x + group.scrollX - v.left - v.translationX
                val cy = y + group.scrollY - v.top - v.translationY
                if (v.visibility != View.VISIBLE || cx < 0 || cy < 0 || cx >= v.width || cy >= v.height) continue
                // Not canScrollHorizontally: one-line labels wrongly say they scroll.
                if (v is CompoundButton || v is HorizontalScrollView || v is EditText) return true
                if (v is ViewGroup && ownsSideways(v, cx, cy)) return true
            }
            return false
        }
    }

    private fun buildNav(): LinearLayout {
        val bar = object : LinearLayout(this) {
            private val dot = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = if (Pal.simple) Pal.LINE else Pal.TEXT }
            override fun dispatchDraw(canvas: android.graphics.Canvas) {
                super.dispatchDraw(canvas)
                // Simple has no decoration: a plain line.
                if (Pal.simple) return canvas.drawRect(0f, 0f, width.toFloat(), ui.dpf(1f), dot)
                var x = ui.dpf(2f)
                while (x < width) { canvas.drawCircle(x, ui.dpf(1f), ui.dpf(1f), dot); x += ui.dpf(5f) }
            }
        }
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setBackgroundColor(Pal.BG) // opaque: the page behind showed through in 2.9
        bar.isClickable = true // don't let taps fall through to the page
        listOf("home" to tr("HOME"), "face" to tr("FACE"), "alerts" to tr("ALERTS"), "data" to tr("DATA"), "app" to tr("APP")).forEachIndexed { i, (icon, label) ->
            val tab = TabView(icon, label)
            tab.setOnClickListener { closeOverlay(); selectTab(i, tab) }
            tabViews += tab
            bar.addView(tab, LinearLayout.LayoutParams(0, ui.dp(80), 1f))
        }
        // Five names must fit side by side in every language: one smaller size for all if needed.
        bar.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ ->
            if (r - l != or - ol) bar.post { fitTabNames((r - l) / tabViews.size - ui.dp(8)) }
        }
        return bar
    }

    private fun fitTabNames(room: Int) {
        val widest = tabViews.maxOf { it.nameWidth() }
        if (widest > room) tabViews.forEach { it.scaleName(room / widest) }
    }

    private inner class TabView(icon: String, label: String) : LinearLayout(this@MainActivity) {
        private val iconDrawable = ThemeIcon(icon, Pal.MUTED, ui.dp(22))
        private val text: TextView = ui.label(label, 11f, Pal.MUTED).apply { isSingleLine = true }
        private val orbit = OrbitView(context)

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = label.lowercase().replaceFirstChar { it.uppercase() }
            addView(View(context).apply { background = iconDrawable }, LayoutParams(ui.dp(22), ui.dp(22)))
            addView(text, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(4) })
            addView(orbit, LayoutParams(ui.dp(26), ui.dp(8)).apply { topMargin = ui.dp(4) })
            Motion.pressable(this)
        }

        fun nameWidth(): Float = text.paint.measureText(text.text.toString())

        fun scaleName(by: Float) = text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, text.textSize * by)

        fun setSelected(on: Boolean, animate: Boolean) {
            isSelected = on
            val c = if (on) Pal.ACCENT else Pal.MUTED
            iconDrawable.color = c
            text.setTextColor(c)
            orbit.visibility = if (on) View.VISIBLE else View.INVISIBLE
            if (on && animate) orbit.play()
        }
    }

    // ---- pushed screen ----

    fun openOverlay(page: Page) {
        overlay?.let { overlayFrame.removeView(it.root) }
        overlayFrame.animate().cancel()
        overlay = page
        page.applyInsets(insetTop, navHeight())
        overlayFrame.addView(page.root, FrameLayout.LayoutParams(MATCH, MATCH))
        overlayFrame.visibility = View.VISIBLE
        back.isEnabled = true
        page.onShow()
        if (ValueAnimator.areAnimatorsEnabled()) {
            overlayFrame.translationX = resources.displayMetrics.widthPixels.toFloat()
            overlayFrame.animate().translationX(0f).setDuration(300L).setInterpolator(DecelerateInterpolator(1.4f)).start()
            Motion.staggerIn(page.content, stepMs = 60L)
        }
    }

    fun closeOverlay() {
        val page = overlay ?: return
        overlay = null
        back.isEnabled = false
        page.onHide()
        val done = {
            overlayFrame.removeView(page.root)
            overlayFrame.visibility = View.GONE
            overlayFrame.translationX = 0f
            if (current >= 0) pages[current]?.onShow()
        }
        if (ValueAnimator.areAnimatorsEnabled()) {
            overlayFrame.animate().translationX(overlayFrame.width.toFloat()).setDuration(300L)
                .setInterpolator(DecelerateInterpolator()).withEndAction(done).start()
        } else done()
    }

    // ---- shared actions ----

    private var messageDialog: AlertDialog? = null

    /**
     * Short messages pop up briefly; long ones (update results, watch replies) open in a dialog
     * that stays until closed, because a toast cuts them off after two lines.
     */
    fun toast(text: CharSequence) {
        if (text.length <= SHORT_MESSAGE && '\n' !in text) {
            Toast.makeText(this, text, Toast.LENGTH_LONG).show()
            return
        }
        if (isFinishing || isDestroyed) return
        messageDialog?.dismiss()
        messageDialog = AlertDialog.Builder(this)
            .setTitle("GlucoFace")
            .setMessage(text)
            .setPositiveButton(tr("OK"), null)
            .show()
    }

    /** Home's "Connect xDrip+ / Nightscout": the Data tab with that source chosen (and saved). */
    fun connectSource(source: DataSource) {
        selectTab(TAB_DATA, null)
        (pages[TAB_DATA] as? DataPage)?.chooseSource(source)
    }

    /** Stores settings, restarts polling if needed and sends them to the watch. */
    fun applySettings(settings: GlucoseSettings, quiet: Boolean = false) {
        store.saveSettings(settings)
        runCatching { GlucoseWidget.updateAll(applicationContext) } // unit, range or theme changed
        // Not lifecycleScope: a theme change recreates this screen at once, which cancelled the
        // send while it waited for Nightscout, so the watch kept the old theme. Send first, too:
        // the watch should not wait for the network.
        val app = applicationContext
        val savedText = getString(R.string.saved)
        val offlineText = getString(R.string.saved_watch_offline)
        settingsScope.launch {
            val sent = runCatching { WearSync.sendSettings(app, settings) }.isSuccess
            if (!quiet || !sent) Toast.makeText(app, if (sent) savedText else offlineText, Toast.LENGTH_SHORT).show()
            if (settings.source == DataSource.NIGHTSCOUT) NightscoutPoller.pollNow(app)
            else NightscoutPoller.cancel(app)
        }
    }

    /**
     * Pulls the latest reading from the selected source right now, then pushes settings, the
     * graph history and the latest reading to the watch (even if unchanged).
     */
    suspend fun syncNow(): String {
        val settings = store.settings()
        val sourcePart = try {
            val fresh = when (settings.source) {
                DataSource.XDRIP -> XDripWebService.fetchLatest()?.let { ReadingPipeline.publish(applicationContext, it) } ?: false
                DataSource.NIGHTSCOUT -> NightscoutPoller.pollNow(applicationContext)
            }
            getString(if (fresh) R.string.sync_new_reading else R.string.sync_no_new_reading)
        } catch (e: IOException) {
            if (settings.source == DataSource.XDRIP) getString(R.string.sync_xdrip_unreachable)
            else getString(R.string.sync_source_failed, e.message ?: e.javaClass.simpleName)
        } catch (e: Exception) {
            getString(R.string.sync_source_failed, e.message ?: e.javaClass.simpleName)
        }
        runCatching {
            val recent = when (settings.source) {
                DataSource.XDRIP -> XDripWebService.fetchRecent()
                DataSource.NIGHTSCOUT ->
                    if (settings.nightscoutUrl.isBlank()) emptyList()
                    else NightscoutClient.fetchRecent(settings.nightscoutUrl, settings.nightscoutToken)
            }
            store.saveHistory(GlucoseHistory.merge(store.history(), recent))
        }
        val watchPart = try {
            runCatching { WearSync.sendHistory(applicationContext, store.history()) }
            val watches = WearSync.syncNow(applicationContext, settings, store.latestReading())
            if (watches.isEmpty()) getString(R.string.sync_no_watch) else getString(R.string.sync_sent, watches.joinToString())
        } catch (e: Exception) {
            getString(R.string.sync_watch_failed, e.message ?: e.javaClass.simpleName)
        }
        return "$sourcePart, $watchPart"
    }

    /** Set while "Force update watch face" shows its report; returns true when it took the answer. */
    var faceResultHandler: ((String) -> Boolean)? = null

    /** The watch reports the outcome of a watch face install/update. */
    private val faceResultListener = MessageClient.OnMessageReceivedListener { event ->
        if (event.path == DataPaths.FACE_RESULT) {
            val text = event.data.decodeToString()
            runOnUiThread {
                if (faceResultHandler?.invoke(text) != true) toast(text)
                if (current >= 0) pages[current]?.onShow()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        awaitingResult = false
        Wearable.getMessageClient(this).addListener(faceResultListener)
        (overlay ?: pages.getOrNull(current))?.onShow()
        lifecycleScope.launch {
            availableUpdate = runCatching { PhoneUpdater.newerRelease(applicationContext) }.getOrNull()
            home()?.showUpdate(availableUpdate)
        }
        if (overlay == null) FirstLaunchSheet.maybeShow(this)
    }

    // ---- phone app updates (GitHub releases) ----

    /** A newer GlucoFace release, once the (twice-daily) check found one. */
    var availableUpdate: PhoneUpdater.Release? = null
        private set
    private var downloading = false

    private fun home() = pages[TAB_HOME] as? HomePage

    /** App → About: checks now and offers the update, or says this is the latest. */
    fun checkForUpdateNow() {
        lifecycleScope.launch {
            val release = try {
                PhoneUpdater.newerRelease(applicationContext, force = true)
            } catch (e: Exception) {
                toast(tr("Couldn't check for updates: %1\$s", e.message ?: e.javaClass.simpleName))
                return@launch
            }
            availableUpdate = release
            home()?.showUpdate(release)
            if (release == null) {
                toast(tr("GlucoFace %1\$s is the latest version.", PhoneUpdater.installedVersion(this@MainActivity)))
            } else {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(tr("GlucoFace %1\$s", release.version))
                    .setMessage(tr("A new version is available. After the phone app updates, it updates the watch app and face by itself."))
                    .setNegativeButton(tr("Later"), null)
                    .setPositiveButton(tr("Install")) { _, _ -> installUpdate(release) }
                    .show()
            }
        }
    }

    fun installUpdate(release: PhoneUpdater.Release) {
        if (downloading) return
        if (!PhoneUpdater.canInstall(this)) {
            toast(tr("Allow GlucoFace to install apps, then come back and tap Install again."))
            PhoneUpdater.openInstallPermission(this)
            return
        }
        downloading = true
        home()?.showProgress(0f)
        lifecycleScope.launch {
            try {
                PhoneUpdater.downloadAndInstall(applicationContext, release) { p -> runOnUiThread { home()?.showProgress(p) } }
            } catch (e: Exception) {
                toast(tr("Update download failed: %1\$s", e.message ?: e.javaClass.simpleName))
            } finally {
                downloading = false
                home()?.showUpdate(availableUpdate)
            }
        }
    }

    override fun onPause() {
        pages.forEach { it?.onLeave() }
        Wearable.getMessageClient(this).removeListener(faceResultListener)
        super.onPause()
    }

    /** File and photo pickers cover this screen too; their answer needs it to stay open. */
    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        awaitingResult = true
        @Suppress("DEPRECATION")
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onStop() {
        super.onStop()
        // Only once the app is really left: see LauncherIcon.apply.
        if (isChangingConfigurations || awaitingResult) return
        // The new icon opens a new card in Recents, so the old one goes.
        if (LauncherIcon.apply(this, store.settings().theme)) finishAndRemoveTask()
    }

    companion object {
        /** Lives as long as the app process, so sending settings survives a screen restart. */
        private val settingsScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private const val FLICK_DP = 500f

        const val TAB_HOME = 0
        const val TAB_FACE = 1
        const val TAB_ALERTS = 2
        const val TAB_DATA = 3
        const val TAB_APP = 4
        const val EXTRA_TAB = "tab"
        /** Longer than this (or multi-line) and a message opens in a dialog instead of a toast. */
        private const val SHORT_MESSAGE = 60
        private const val STATE_TAB = "tab"
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    }
}

/**
 * One screen: a scrolling column of cards. [content] holds the cards (they animate in one after
 * another); [onShow] refreshes data each time the screen appears.
 */
abstract class Page(val host: MainActivity) {
    protected val ui get() = host.ui
    protected val store get() = host.store

    val content: LinearLayout = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        dividerDrawable = object : android.graphics.drawable.ColorDrawable(0) {
            override fun getIntrinsicHeight() = host.ui.dp(16)
        }
    }
    /** Room the status bar (top) and the tab bar (bottom) take; set by [applyInsets]. */
    protected var insetTop = 0
    protected var insetBottom = 0

    protected val scroll = ScrollView(host).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        clipToPadding = false
        addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    open val root: View get() = scroll

    open fun applyInsets(top: Int, bottom: Int) {
        insetTop = top
        insetBottom = bottom
        content.setPadding(ui.dp(20), top + ui.dp(20), ui.dp(20), bottom + ui.dp(24))
    }

    fun scrollToTop() = scroll.smoothScrollTo(0, 0)

    /** Adds a card (full width). */
    protected fun add(view: View): View {
        content.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return view
    }

    /** Page header: dot-matrix title, optional back arrow and sub line. */
    protected fun header(title: String, sub: String? = null, onBack: (() -> Unit)? = null): View {
        val row = ui.row(12)
        if (onBack != null) {
            row.addView(View(host).apply {
                background = ThemeIcon("back", Pal.ACCENT, ui.dp(24))
                contentDescription = tr("Back")
                isClickable = true
                setOnClickListener { onBack() }
            }, LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)))
        }
        val texts = ui.column(4)
        texts.addView(ui.title(title))
        if (sub != null) texts.addView(ui.label(sub))
        row.addView(texts)
        row.setPadding(0, ui.dp(8), 0, 0)
        return row
    }

    open fun onShow() {}
    open fun onHide() {}
    /** The app is being left (another app, Home, the screen going off). */
    open fun onLeave() {}
}
