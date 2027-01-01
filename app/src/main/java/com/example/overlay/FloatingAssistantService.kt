package com.example.overlay

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.MemoApplication
import com.example.R
import com.example.data.MemoRepository
import com.example.data.MemoSettings
import com.example.domain.AssistantTurnProcessor
import com.example.domain.DeviceActionHelper
import com.example.domain.DictationState
import com.example.domain.PendingAction
import com.example.voice.SttErrorKind
import com.example.voice.VoiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingAssistantService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var voiceManager: VoiceManager

    private var orbView: View? = null
    private var orbParams: WindowManager.LayoutParams? = null
    private var popupView: View? = null
    private var popupParams: WindowManager.LayoutParams? = null

    private var currentSettings = MemoSettings()
    private var currentPending: PendingAction? = null
    private var currentDictation = DictationState()
    private var lastReplyText: String = ""
    private var lastUserText: String = ""
    private var isProcessingTurn: Boolean = false
    private var dictationSilenceRetries: Int = 0
    private var turnJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            stopSelf()
            return
        }

        ensureNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        voiceManager = VoiceManager(this) { transcript ->
            dictationSilenceRetries = 0
            handleSpokenTranscript(transcript)
        }

        voiceManager.onSpeakingFinished = {
            if ((currentDictation.isActive || currentPending is PendingAction.NameDictation) &&
                !isProcessingTurn &&
                dictationSilenceRetries < 2
            ) {
                serviceScope.launch {
                    delay(420L)
                    if (currentDictation.isActive || currentPending is PendingAction.NameDictation) {
                        startListeningFromOverlay()
                    }
                }
            }
        }

        voiceManager.onSttError = { kind, _, msg ->
            if (currentDictation.isActive && kind == SttErrorKind.SILENCE && dictationSilenceRetries < 2) {
                dictationSilenceRetries++
                serviceScope.launch {
                    delay(450L)
                    if (currentDictation.isActive) startListeningFromOverlay()
                }
            } else if (popupView?.isAttachedToWindow == true && msg.isNotBlank()) {
                updatePopupUi(
                    status = msg,
                    userText = lastUserText,
                    replyText = lastReplyText.ifBlank { msg },
                )
            }
            refreshOrbVisuals()
        }

        observePreferences()
        attachOrbOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                serviceScope.launch {
                    runCatching {
                        (application as MemoApplication).container.preferences.setFloatingBubbleEnabled(false)
                    }
                    stopSelf()
                }
            }
            ACTION_LISTEN_NOW -> startListeningFromOverlay()
        }
        return START_STICKY
    }

    private fun observePreferences() {
        val prefs = (application as MemoApplication).container.preferences
        serviceScope.launch {
            prefs.settingsFlow.collect { s ->
                currentSettings = s
                voiceManager.setLanguage(s.appLanguage)
                voiceManager.updateSttEngineMode(s.sttEngineMode)
                voiceManager.updateSttTuning(s.sttPauseMs, s.sttAutoOfflineFallback)
                voiceManager.updateTtsSettings(
                    enabled = s.ttsEnabled,
                    rate = s.ttsSpeechRate,
                    pitch = s.ttsPitch,
                    selectedVoiceName = s.selectedTtsVoiceName,
                )
                refreshOrbVisuals()
            }
        }
        serviceScope.launch {
            voiceManager.uiState.collect { vs ->
                if (vs.partialTranscript.isNotBlank() && popupView?.isAttachedToWindow == true) {
                    updatePopupUi(
                        status = if (isArabic()) "يستمع…" else "À l’écoute…",
                        userText = "« ${vs.partialTranscript} »",
                        replyText = lastReplyText,
                    )
                }
                refreshOrbVisuals()
            }
        }
    }

    private fun isArabic(): Boolean = currentSettings.appLanguage.lowercase().startsWith("ar")

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun attachOrbOverlay() {
        if (orbView != null) return
        val density = resources.displayMetrics.density
        val metrics = resources.displayMetrics
        val sizePx = (60 * density).toInt()
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_floating_orb, null)

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (metrics.widthPixels - sizePx - (16 * density).toInt()).coerceAtLeast(0)
            y = (130 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                        params.x = (initialX + dx).coerceIn(0, (metrics.widthPixels - sizePx).coerceAtLeast(0))
                        params.y = (initialY + dy).coerceIn((24 * density).toInt(), (metrics.heightPixels - sizePx - (40 * density).toInt()).coerceAtLeast(0))
                        runCatching { windowManager.updateViewLayout(v, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        v.performClick()
                        onOrbTapped()
                    }
                    true
                }
                else -> false
            }
        }

        orbView = view
        orbParams = params
        runCatching { windowManager.addView(view, params) }
        refreshOrbVisuals()
    }

    private fun onOrbTapped() {
        val vs = voiceManager.uiState.value
        if (vs.isListening) {
            voiceManager.stopListening()
            refreshOrbVisuals()
        } else {
            startListeningFromOverlay()
        }
    }

    private fun startListeningFromOverlay() {
        val isAr = isArabic()
        showPopupOverlay()
        updatePopupUi(
            status = if (currentDictation.isActive) {
                if (isAr) "الإملاء نشط — قل « أوقف الإملاء » عند الانتهاء" else "Dictée en cours — dis « arrête dicter » pour finir"
            } else {
                if (isAr) "أستمع إليك الآن…" else "Je t’écoute…"
            },
            userText = lastUserText,
            replyText = lastReplyText.ifBlank {
                if (isAr) "تحدّث الآن (ملاحظة، موقع، موسيقى، تنزيلات، إملاء…)"
                else "Parle maintenant (note, site web, musique, téléchargements, dicter…)"
            },
        )
        voiceManager.stopSpeaking()
        voiceManager.startListening()
        refreshOrbVisuals()
    }

    private fun handleSpokenTranscript(transcript: String) {
        val clean = transcript.trim()
        if (clean.isEmpty()) return
        lastUserText = clean
        val isAr = isArabic()
        showPopupOverlay()
        updatePopupUi(
            status = if (isAr) "جاري المعالجة…" else "Réflexion…",
            userText = clean,
            replyText = lastReplyText,
        )
        turnJob?.cancel()
        turnJob = serviceScope.launch {
            isProcessingTurn = true
            val container = (application as MemoApplication).container
            val latestSettings = runCatching { container.preferences.settingsFlow.first() }.getOrDefault(currentSettings)
            val providers = container.onlineProviderStore.providers.value
            val outcome = AssistantTurnProcessor.processOverlayTurn(
                context = this@FloatingAssistantService,
                rawText = clean,
                settings = latestSettings,
                onlineProviders = providers,
                repository = container.repository,
                commandEngine = container.commandEngine,
                learnedMemoryStore = container.learnedMemoryStore,
                modelManager = container.modelManager,
                llmEngine = container.localLlmEngine,
                currentPending = currentPending,
                currentDictation = currentDictation,
                lastAssistantReply = lastReplyText,
            )
            currentPending = outcome.nextPending
            currentDictation = outcome.nextDictation
            lastReplyText = outcome.replyText
            isProcessingTurn = false

            if (latestSettings.journalEnabled) {
                val tid = latestSettings.activeThreadId.coerceAtLeast(MemoRepository.DEFAULT_THREAD_ID)
                container.repository.addJournalEntry(
                    speaker = "USER",
                    text = outcome.userText,
                    source = "Flottant",
                    linkedNoteId = outcome.linkedNoteId,
                    threadId = tid,
                )
                container.repository.addJournalEntry(
                    speaker = "MEMO",
                    text = outcome.replyText,
                    source = "${outcome.source} (Pop-up)",
                    linkedNoteId = outcome.linkedNoteId,
                    threadId = tid,
                )
            }

            showPopupOverlay()
            updatePopupUi(
                status = outcome.source,
                userText = outcome.userText,
                replyText = outcome.replyText,
            )
            refreshOrbVisuals()

            if (voiceManager.isTtsUsable()) {
                voiceManager.speak(outcome.replyText)
            } else {
                voiceManager.onSpeakingFinished?.invoke()
            }
        }
    }

    @SuppressLint("InflateParams")
    private fun showPopupOverlay() {
        val existing = popupView
        if (existing != null && existing.isAttachedToWindow) return

        val density = resources.displayMetrics.density
        val metrics = resources.displayMetrics
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_floating_popup, null)

        val maxWidth = (440 * density).toInt()
        val widthPx = minOf((metrics.widthPixels - (24 * density).toInt()).coerceAtLeast(280), maxWidth)

        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (56 * density).toInt()
        }

        view.findViewById<ImageButton>(R.id.btn_popup_close).setOnClickListener {
            hidePopupOverlay()
        }
        view.findViewById<Button>(R.id.btn_popup_open_app).setOnClickListener {
            val launch = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(launch)
            hidePopupOverlay()
        }
        view.findViewById<Button>(R.id.btn_popup_listen).setOnClickListener {
            val vs = voiceManager.uiState.value
            if (vs.isListening) {
                voiceManager.stopListening()
            } else {
                startListeningFromOverlay()
            }
        }
        view.findViewById<Button>(R.id.btn_popup_dictate).setOnClickListener {
            if (currentDictation.isActive) {
                handleSpokenTranscript(if (isArabic()) "أوقف الإملاء" else "arrête dicter")
            } else {
                handleSpokenTranscript(if (isArabic()) "ابدأ الإملاء" else "dicter")
                startListeningFromOverlay()
            }
        }
        view.findViewById<Button>(R.id.btn_popup_copy).setOnClickListener {
            val isAr = isArabic()
            val (_, msg) = DeviceActionHelper.copyToClipboard(this, lastReplyText, currentSettings.assistantName, isAr)
            updatePopupUi(status = msg, userText = lastUserText, replyText = lastReplyText)
        }
        view.findViewById<Button>(R.id.btn_popup_confirm).setOnClickListener {
            val replyWord = if (currentPending is PendingAction.NameDictation) {
                if (isArabic()) "تلقائي" else "auto"
            } else {
                if (isArabic()) "نعم" else "oui"
            }
            handleSpokenTranscript(replyWord)
        }
        view.findViewById<Button>(R.id.btn_popup_cancel).setOnClickListener {
            handleSpokenTranscript(if (isArabic()) "لا" else "non")
        }

        popupView = view
        popupParams = params
        runCatching { windowManager.addView(view, params) }
    }

    private fun updatePopupUi(status: String, userText: String, replyText: String) {
        val view = popupView ?: return
        val isAr = isArabic()
        view.findViewById<TextView>(R.id.tv_popup_title).text = currentSettings.assistantName
        view.findViewById<TextView>(R.id.tv_popup_status).text = status

        val tvUser = view.findViewById<TextView>(R.id.tv_popup_user)
        if (userText.isBlank()) {
            tvUser.visibility = View.GONE
        } else {
            tvUser.visibility = View.VISIBLE
            tvUser.text = userText
        }

        val tvReply = view.findViewById<TextView>(R.id.tv_popup_reply)
        val dictationInfo = if (currentDictation.isActive && currentDictation.combinedText.isNotBlank()) {
            "\n\n[Dictée : ${currentDictation.combinedText.take(180)}]"
        } else ""
        tvReply.text = (replyText + dictationInfo).trim()

        val confirmRow = view.findViewById<LinearLayout>(R.id.ll_popup_confirm_row)
        val btnConfirm = view.findViewById<Button>(R.id.btn_popup_confirm)
        val btnCancel = view.findViewById<Button>(R.id.btn_popup_cancel)
        if (currentPending != null) {
            confirmRow.visibility = View.VISIBLE
            btnConfirm.text = when (val p = currentPending) {
                is PendingAction.NameDictation -> if (isAr) "حفظ باسم « ${p.suggestedTitle.take(16)} »" else "Auto : « ${p.suggestedTitle.take(16)} »"
                else -> if (isAr) "نعم / تأكيد" else "Oui / Confirmer"
            }
            btnCancel.text = if (isAr) "إلغاء" else "Annuler"
        } else {
            confirmRow.visibility = View.GONE
        }

        val btnListen = view.findViewById<Button>(R.id.btn_popup_listen)
        btnListen.text = when {
            voiceManager.uiState.value.isListening -> if (isAr) "إيقاف" else "Stop"
            else -> if (isAr) "تحدّث" else "Parler"
        }

        val btnDictate = view.findViewById<Button>(R.id.btn_popup_dictate)
        btnDictate.text = if (currentDictation.isActive) {
            if (isAr) "إنهاء الإملاء" else "Arrêter dictée"
        } else {
            if (isAr) "إملاء" else "Dicter"
        }

        view.findViewById<Button>(R.id.btn_popup_open_app).text = if (isAr) "فتح" else "Ouvrir"
        view.findViewById<Button>(R.id.btn_popup_copy).text = if (isAr) "نسخ" else "Copier"
    }

    private fun refreshOrbVisuals() {
        val view = orbView ?: return
        val vs = voiceManager.uiState.value
        val badge = view.findViewById<TextView>(R.id.tv_orb_badge)
        when {
            currentDictation.isActive -> {
                view.setBackgroundResource(R.drawable.bg_floating_orb_dictating)
                badge.visibility = View.VISIBLE
            }
            vs.isListening -> {
                view.setBackgroundResource(R.drawable.bg_floating_orb_listening)
                badge.visibility = View.GONE
            }
            else -> {
                view.setBackgroundResource(R.drawable.bg_floating_orb)
                badge.visibility = View.GONE
            }
        }
    }

    private fun hidePopupOverlay() {
        voiceManager.stopListening()
        popupView?.let { v ->
            if (v.isAttachedToWindow) {
                runCatching { windowManager.removeView(v) }
            }
        }
        popupView = null
        refreshOrbVisuals()
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.floating_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.floating_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, FloatingAssistantService::class.java).apply { action = ACTION_STOP_SERVICE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_live)
            .setContentTitle(getString(R.string.floating_notif_title))
            .setContentText(getString(R.string.floating_notif_text))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.floating_stop), stopIntent)
            .build()
    }

    override fun onDestroy() {
        turnJob?.cancel()
        hidePopupOverlay()
        orbView?.let { v ->
            if (v.isAttachedToWindow) {
                runCatching { windowManager.removeView(v) }
            }
        }
        orbView = null
        if (::voiceManager.isInitialized) {
            voiceManager.release()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "memo_floating_overlay"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_STOP_SERVICE = "com.example.overlay.STOP"
        const val ACTION_LISTEN_NOW = "com.example.overlay.LISTEN_NOW"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (!hasMic) return
            val intent = Intent(context, FloatingAssistantService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingAssistantService::class.java))
        }
    }
}
