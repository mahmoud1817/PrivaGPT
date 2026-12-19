package com.privagpt.mobile.features.keyboardtranslate

import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Point
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.ui.theme.AppLocale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A direct Android IME. Only the optional translation panel ever retains a transient draft. */
class TranslationKeyboardService : InputMethodService() {
    private data class Preview(
        val snapshot: TranslationKeyboardDraft.Snapshot,
        val connection: InputConnection,
        val text: String
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val draft = TranslationKeyboardDraft()
    private val defaults by lazy { KeyboardDefaults(this) }
    private var policy = KeyboardEditorPolicy.of(InputType.TYPE_NULL, 0)
    private var editorActive = false
    private var selection = false
    private var selectionStart = -1
    private var selectionEnd = -1
    private var language = KeyboardLanguage.EN
    private var page = KeyboardPage.LETTERS
    private var shift = Shift.OFF
    private var shiftPressedAt = 0L
    private var inDraft = false
    private var seededBeforeCursorChars = 0
    private val letterButtons = mutableListOf<Button>()
    private var shiftKeyButton: Button? = null
    private var translationSource: KeyboardTranslationLanguages.Option? = null
    private var translationTarget = KeyboardTranslationLanguages.target(null, -1, preferArabic = true)
    private var draftAction = KeyboardDraftAction.TRANSLATE
    private var translationJob: Job? = null
    private var preview: Preview? = null
    private var notice = ""
    private var layoutMenu: PopupMenu? = null
    private var repeatEnabled = false
    private var repeated = false
    private val repeatDelete = object : Runnable {
        override fun run() {
            if (!repeatEnabled || !editorActive) return
            repeated = true
            backspace()
            handler.postDelayed(this, 65L)
        }
    }

    private var root: LinearLayout? = null
    private lateinit var keys: LinearLayout
    private lateinit var layoutButton: Button
    private lateinit var sourceButton: Button
    private lateinit var draftToggle: Button
    private lateinit var tools: LinearLayout
    private lateinit var languagesRow: LinearLayout
    private lateinit var modeTranslateBtn: Button
    private lateinit var modeRewriteBtn: Button
    private lateinit var modeSummarizeBtn: Button
    private lateinit var targetButton: Button
    private lateinit var translateButton: Button
    private lateinit var pasteButton: Button
    private lateinit var insertButton: Button
    private lateinit var clearButton: Button
    private lateinit var draftText: TextView
    private lateinit var previewText: TextView
    private lateinit var previewScroll: ScrollView
    private lateinit var status: TextView

    private var arabicUi = false
    private fun tr(ar: String, en: String) = if (arabicUi) ar else en
    private val dark get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    private fun c(day: String, night: String) = Color.parseColor(if (dark) night else day)
    private val fg get() = c("#182536", "#EDF3FA")
    private val soft get() = c("#415970", "#BBCCDD")
    private val wide get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    private val keyHeight get() = if (wide) 36 else 49

    override fun onCreate() {
        super.onCreate()
        arabicUi = AppLocale.isArabic(this)
        readDefaults()
    }
    private fun readDefaults() {
        language = defaults.layout(arabicUi)
        translationSource = defaults.source()
        translationTarget = defaults.target(arabicUi)
    }
    override fun onEvaluateFullscreenMode() = false

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        val code = newSubtype?.languageTag?.takeIf(String::isNotBlank)?.substringBefore('-')
        @Suppress("DEPRECATION")
        val languageCode = code ?: newSubtype?.locale?.substringBefore('_')
        KeyboardLanguage.entries.firstOrNull { it.tag == languageCode }?.let(::selectTypingLanguage)
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        configureEditor(attribute)
    }
    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        configureEditor(info)
    }
    override fun onFinishInputView(finishingInput: Boolean) {
        finishEditor()
        super.onFinishInputView(finishingInput)
    }
    override fun onFinishInput() {
        finishEditor()
        super.onFinishInput()
    }
    override fun onUnbindInput() {
        finishEditor()
        super.onUnbindInput()
    }
    override fun onDestroy() {
        finishEditor()
        scope.cancel()
        root = null
        super.onDestroy()
    }
    private fun configureEditor(info: EditorInfo?) {
        finishEditor()
        readDefaults()
        policy = KeyboardEditorPolicy.of(
            info?.inputType ?: InputType.TYPE_NULL, info?.imeOptions ?: 0,
            info?.actionId ?: 0, !info?.actionLabel.isNullOrBlank()
        )
        editorActive = info != null
        selectionStart = info?.initialSelStart ?: -1
        selectionEnd = info?.initialSelEnd ?: -1
        selection = selectionStart >= 0 && selectionEnd >= 0 && selectionStart != selectionEnd
        page = KeyboardPage.LETTERS
        shift = if (language.cased && policy.autoCapitalize && selectionStart == 0) Shift.ONCE else Shift.OFF
        shiftPressedAt = 0L
        rebuildKeys()
        render()
        root?.let { ViewCompat.requestApplyInsets(it) }
    }
    private fun finishEditor() {
        editorActive = false
        selection = false
        selectionStart = -1
        selectionEnd = -1
        stopRepeating()
        layoutMenu?.dismiss()
        layoutMenu = null
        leaveDraft()
    }
    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (inDraft && (selectionStart != newSelStart || selectionEnd != newSelEnd)) {
            // Never insert a translated draft after the user moves to a different position.
            leaveDraft()
            rebuildKeys()
        }
        selectionStart = newSelStart
        selectionEnd = newSelEnd
        selection = newSelStart >= 0 && newSelEnd >= 0 && newSelStart != newSelEnd
    }
    private fun leaveDraft() {
        inDraft = false
        seededBeforeCursorChars = 0
        draft.editorChanged(false)
        cancelPending()
        notice = ""
        render()
    }
    private fun cancelPending() {
        translationJob?.cancel()
        translationJob = null
        preview = null
    }
    private fun toggleDraft() {
        if (inDraft) {
            leaveDraft()
        } else if (editorActive && policy.translate) {
            inDraft = true
            seededBeforeCursorChars = 0
            draft.editorChanged(true)
            seedDraftFromCurrentEditor()
            notice = if (draft.text.isNotBlank()) {
                tr("تم استيراد النص المكتوب للترجمة مباشرةً.", "Imported existing field text for instant translation.")
            } else ""
            render()
        }
        rebuildKeys()
    }

    private fun seedDraftFromCurrentEditor() {
        val connection = currentInputConnection ?: return
        val selectedText = runCatching { connection.getSelectedText(0)?.toString() }.getOrNull().orEmpty()
        if (selectedText.isNotBlank()) {
            seededBeforeCursorChars = 0
            draft.set(selectedText)
            return
        }
        val extracted = runCatching {
            connection.getExtractedText(ExtractedTextRequest(), 0)?.text?.toString()
        }.getOrNull()
        if (!extracted.isNullOrBlank()) {
            val limited = extracted.take(1_500)
            // When full text is extracted and no range is selected, remember characters before cursor so Insert replaces cleanly.
            val before = runCatching { connection.getTextBeforeCursor(1_500, 0)?.toString() }.getOrNull().orEmpty()
            if (before == extracted && before.length <= 1_500) {
                seededBeforeCursorChars = before.length
                draft.set(before)
                return
            }
        }
        val beforeCursor = runCatching { connection.getTextBeforeCursor(1_500, 0)?.toString() }.getOrNull().orEmpty()
        if (beforeCursor.isNotBlank()) {
            seededBeforeCursorChars = beforeCursor.length
            draft.set(beforeCursor)
        }
    }

    private fun pasteFromClipboardIntoDraft() {
        if (!inDraft || !policy.translate) return
        val cm = getSystemService(ClipboardManager::class.java)
        val clipText = runCatching {
            cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        }.getOrNull().orEmpty().trim()
        if (clipText.isBlank()) {
            notice = tr("الحافظة فارغة حاليًا.", "Clipboard is empty.")
            render()
            return
        }
        editDraft {
            if (draft.text.isBlank()) {
                seededBeforeCursorChars = 0
                draft.set(clipText)
            } else {
                draft.append(if (draft.text.endsWith(" ")) clipText else " $clipText")
            }
        }
        notice = tr("تم لصق النص في خانة الترجمة.", "Pasted clipboard text into translation.")
        render()
    }

    override fun onCreateInputView(): View {
        arabicUi = AppLocale.isArabic(this)
        return LinearLayout(this).apply {
            root = this
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(c("#E6EDF4", "#101925"))
            setPadding(dp(4), dp(3), dp(4), dp(3))
            val top = row()
            addView(top)
            layoutButton = key(top, "", 1.42f, true, dp(if (wide) 39 else 46), onClick = ::chooseTypingLanguage)
            draftToggle = key(top, "", 1f, true, dp(if (wide) 39 else 46)) {
                if (policy.translate) toggleDraft() else android.widget.Toast.makeText(
                    this@TranslationKeyboardService,
                    tr("الترجمة غير متاحة في حقول الروابط أو العناوين أو الحقول المحمية. يمكنك تغيير لغة الكتابة.",
                        "Translation is unavailable in address or protected fields. You can still switch the typing language."),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            key(top, "⌨", 0.55f, true, dp(if (wide) 39 else 46), onClick = ::systemPicker).contentDescription =
                tr("لوحات مفاتيح أندرويد", "Android keyboards")

            tools = LinearLayout(this@TranslationKeyboardService).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(2), dp(4), dp(3))
            }
            addView(tools)
            val modeRow = row()
            tools.addView(modeRow)
            modeTranslateBtn = key(modeRow, tr("🌐 ترجمة", "🌐 Translate"), 1f, true, dp(36)) {
                setDraftAction(KeyboardDraftAction.TRANSLATE)
            }
            modeRewriteBtn = key(modeRow, tr("✏️ إعادة صياغة", "✏️ Rewrite"), 1.1f, false, dp(36)) {
                setDraftAction(KeyboardDraftAction.REWRITE)
            }
            modeSummarizeBtn = key(modeRow, tr("📝 تلخيص", "📝 Summarize"), 1f, false, dp(36)) {
                setDraftAction(KeyboardDraftAction.SUMMARIZE)
            }
            languagesRow = row()
            tools.addView(languagesRow)
            sourceButton = key(languagesRow, "", 1f, true, dp(38), onClick = ::chooseSource)
            targetButton = key(languagesRow, "", 1f, true, dp(38), onClick = ::chooseTarget)
            draftText = paragraph(15f, if (wide) 1 else 2).apply {
                setOnLongClickListener {
                    pasteFromClipboardIntoDraft()
                    true
                }
            }
            tools.addView(draftText)
            previewText = paragraph(15f, Int.MAX_VALUE).apply { ellipsize = null }
            previewScroll = ScrollView(this@TranslationKeyboardService).apply {
                isFillViewport = true
                addView(previewText)
            }
            tools.addView(previewScroll, LinearLayout.LayoutParams(-1, dp(if (wide) 36 else 63)))
            status = paragraph(12f, if (wide) 1 else 2).apply { setTextColor(soft) }
            tools.addView(status)
            val actions = row()
            tools.addView(actions)
            pasteButton = key(actions, tr("📋 لصق", "📋 Paste"), 0.85f, true, dp(40), onClick = ::pasteFromClipboardIntoDraft)
            translateButton = key(actions, tr("ترجم", "Translate"), 1.05f, true, dp(40), onClick = ::translate)
            insertButton = key(actions, tr("إدراج الترجمة", "Insert translation"), 1.35f, true, dp(40), onClick = ::insert)
            clearButton = key(actions, tr("مسح", "Clear"), 0.68f, true, dp(40)) {
                seededBeforeCursorChars = 0
                editDraft { draft.clear() }
            }
            keys = LinearLayout(this@TranslationKeyboardService).apply { orientation = LinearLayout.VERTICAL }
            addView(keys)
            installNavigationClearance(this)
            rebuildKeys()
            render()
        }
    }

    /**
     * The service is its own window. Protect the key rows from navigation, cutout and
     * mandatory gestures, but don't pad twice when Android has already inset the IME.
     */
    private fun installNavigationClearance(view: LinearLayout) {
        val insetTypes = WindowInsetsCompat.Type.navigationBars() or
            WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.mandatorySystemGestures()
        fun update(insets: WindowInsetsCompat?) {
            if (view.width <= 0 || view.height <= 0 || root !== view) return
            val manager = getSystemService(WindowManager::class.java)
            val location = IntArray(2).also(view::getLocationOnScreen)
            val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                manager?.maximumWindowMetrics?.bounds
            } else {
                @Suppress("DEPRECATION")
                view.display?.let { display ->
                    val size = Point()
                    display.getRealSize(size)
                    Rect(0, 0, size.x, size.y)
                }
            }
            val stable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                manager?.maximumWindowMetrics?.windowInsets?.let {
                    WindowInsetsCompat.toWindowInsetsCompat(it).getInsets(insetTypes)
                }
            } else null
            val actual = insets?.getInsets(insetTypes)
            val left = dp(4) + KeyboardViewport.uncoveredInset(
                maxOf(actual?.left ?: 0, stable?.left ?: 0), bounds?.let { location[0] - it.left } ?: 0
            )
            val right = dp(4) + KeyboardViewport.uncoveredInset(
                maxOf(actual?.right ?: 0, stable?.right ?: 0), bounds?.let { it.right - location[0] - view.width } ?: 0
            )
            val bottom = dp(4) + KeyboardViewport.uncoveredInset(
                maxOf(actual?.bottom ?: 0, stable?.bottom ?: 0), bounds?.let { it.bottom - location[1] - view.height } ?: 0
            )
            if (view.paddingLeft != left || view.paddingRight != right || view.paddingBottom != bottom) {
                view.setPadding(left, dp(3), right, bottom)
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            view.post { update(insets) }
            insets
        }
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            view.post { update(ViewCompat.getRootWindowInsets(view)) }
        }
        view.post { ViewCompat.requestApplyInsets(view) }
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL
        setBaselineAligned(false)
    }
    private fun paragraph(size: Float, lines: Int) = TextView(this).apply {
        textSize = size
        setTextColor(fg)
        maxLines = lines
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        setPadding(dp(5), dp(1), dp(5), dp(1))
    }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun key(
        row: LinearLayout, caption: String, weight: Float = 1f, accent: Boolean = false,
        height: Int = dp(keyHeight), instantDown: Boolean = false, compactKey: Boolean = false, onClick: () -> Unit
    ): Button = Button(this).apply {
        text = caption
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        elevation = 0f
        stateListAnimator = null
        textSize = when {
            height <= dp(38) || caption.length > 3 -> 12f
            compactKey -> if (wide) 14.5f else 16.5f
            else -> if (wide) 16f else 19f
        }
        setPadding(0, 0, 0, 0)
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(fg)
        val surface = GradientDrawable().apply {
            cornerRadius = dp(9).toFloat()
            setColor(if (accent) c("#BCD9F2", "#253D56") else c("#FFFFFF", "#24313F"))
        }
        background = RippleDrawable(ColorStateList.valueOf(c("#30336DB5", "#3977C4FF")), surface, null)
        if (instantDown) {
            // Fast Gboard-like key commit on ACTION_DOWN for zero-lag two-thumb typing
            var downCommitted = false
            setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        downCommitted = true
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onClick()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        if (downCommitted) {
                            downCommitted = false
                            return@setOnTouchListener true
                        }
                    }
                }
                false
            }
        }
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
        val hMargin = dp(if (compactKey) 1 else 2)
        row.addView(this, LinearLayout.LayoutParams(0, height, weight).apply {
            setMargins(hMargin, dp(2), hMargin, dp(2))
        })
    }

    private fun cyclePrimaryLanguage() {
        if (!editorActive) return
        val next = when (language) {
            KeyboardLanguage.AR -> KeyboardLanguage.EN
            KeyboardLanguage.EN -> KeyboardLanguage.AR
            else -> if (arabicUi) KeyboardLanguage.AR else KeyboardLanguage.EN
        }
        selectTypingLanguage(next)
    }

    private fun systemPicker() {
        getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }
    private fun chooseTypingLanguage() {
        if (!editorActive || !::layoutButton.isInitialized || !layoutButton.isEnabled) return
        openMenu(layoutButton, KeyboardLanguage.entries.map { it.label to (it == language) }) { index ->
            selectTypingLanguage(KeyboardLanguage.entries[index])
        }
    }

    private fun selectTypingLanguage(selected: KeyboardLanguage) {
        language = selected
        defaults.setLayout(language)
        shift = Shift.OFF
        shiftPressedAt = 0L
        page = KeyboardPage.LETTERS
        rebuildKeys()
        render()
    }

    private fun openMenu(anchor: View, choices: List<Pair<String, Boolean>>, select: (Int) -> Unit) {
        layoutMenu?.dismiss()
        layoutMenu = PopupMenu(this, anchor).apply {
            choices.forEachIndexed { index, (title, checked) ->
                menu.add(0, index, index, title).isCheckable = true
                menu.findItem(index)?.isChecked = checked
            }
            setOnMenuItemClickListener { select(it.itemId); true }
            show()
        }
    }

    private fun changeShift() {
        val now = SystemClock.uptimeMillis()
        shift = when {
            shift == Shift.LOCKED -> Shift.OFF
            shift == Shift.ONCE && language.cased && shiftPressedAt > 0L &&
                now - shiftPressedAt < 380 -> Shift.LOCKED
            shift == Shift.ONCE -> Shift.OFF
            else -> Shift.ONCE
        }
        shiftPressedAt = now
        if (!updateLettersCaseInPlace()) {
            rebuildKeys()
        }
    }

    /** Fast zero-allocation in-place shift update so typing capital letters never tears down 35 Views. */
    private fun updateLettersCaseInPlace(): Boolean {
        if (page != KeyboardPage.LETTERS || letterButtons.isEmpty()) return false
        val rows = KeyboardLayouts.rows(language, page, shift)
        val flat = rows.flatten()
        if (flat.size != letterButtons.size) return false
        flat.forEachIndexed { idx, lit ->
            letterButtons[idx].text = lit
        }
        shiftKeyButton?.text = if (language == KeyboardLanguage.AR) {
            if (shift == Shift.OFF) "⇧" else "⬆"
        } else {
            if (shift == Shift.OFF) "⇧" else if (shift == Shift.ONCE) "⬆" else "⇪"
        }
        return true
    }

    private fun rebuildKeys() {
        if (!::keys.isInitialized) return
        stopRepeating()
        letterButtons.clear()
        shiftKeyButton = null
        keys.removeAllViews()
        val keypad = policy.layout in setOf(EditorLayout.NUMERIC, EditorLayout.PHONE, EditorLayout.DATETIME)
        val arabicLetters = !keypad && language == KeyboardLanguage.AR && page == KeyboardPage.LETTERS
        val rows = if (keypad) KeyboardLayouts.keypad(policy) else KeyboardLayouts.rows(language, page, shift)
        for ((index, buttons) in rows.withIndex()) {
            val r = row()
            if (!keypad && !arabicLetters && page == KeyboardPage.LETTERS && index == rows.lastIndex) {
                shiftKeyButton = key(r, if (shift == Shift.OFF) "⇧" else if (shift == Shift.ONCE) "⬆" else "⇪", 1.22f, true, onClick = ::changeShift).also {
                    it.contentDescription = tr("تبديل الحروف والأشكال", "Shift or alternative letters")
                }
            }
            buttons.forEach { _ ->
                val initialIndex = letterButtons.size
                val initialLit = buttons[letterButtons.size - rows.take(index).sumOf { it.size }]
                val alternatives = if (!keypad && page == KeyboardPage.LETTERS)
                    KeyboardLayouts.alternatives(language, initialLit, shift) else emptyList()
                val button = key(
                    row = r,
                    caption = initialLit,
                    instantDown = alternatives.isEmpty(),
                    compactKey = buttons.size >= 11
                ) {
                    val currentLit = letterButtons.getOrNull(initialIndex)?.text?.toString() ?: initialLit
                    type(currentLit)
                }
                letterButtons.add(button)
                if (alternatives.isNotEmpty()) button.setOnLongClickListener {
                    val curAlternates = KeyboardLayouts.alternatives(language, button.text.toString(), shift)
                    if (curAlternates.isNotEmpty()) {
                        openMenu(button, curAlternates.map { it to false }) { altIdx -> type(curAlternates[altIdx]) }
                    }
                    true
                }
            }
            if (!keypad && !arabicLetters && index == rows.lastIndex) deleteKey(r, 1.25f)
            keys.addView(r)
        }
        val nav = row()
        if (keypad) {
            deleteKey(nav, 1.1f)
            key(nav, enterLabel(), 1.25f, true, onClick = ::enter)
        } else {
            if (arabicLetters) {
                shiftKeyButton = key(nav, if (shift == Shift.OFF) "⇧" else "⬆", 0.72f, true, onClick = ::changeShift).also {
                    it.contentDescription = tr("حروف عربية إضافية وتشكيل", "Arabic alternatives and diacritics")
                }
            }
            key(nav, if (page == KeyboardPage.LETTERS) "123" else "ABC", 0.82f, true) {
                page = if (page == KeyboardPage.LETTERS) KeyboardPage.SYMBOLS else KeyboardPage.LETTERS
                rebuildKeys()
            }
            // Dedicated 1-tap Globe language toggle right next to spacebar (like Gboard!)
            key(nav, "🌐", 0.78f, true, onClick = ::cyclePrimaryLanguage).apply {
                contentDescription = tr("تبديل اللغة بسرعة (اضغط مطولًا لقائمة اللغات)", "Switch language (hold for all languages)")
                setOnLongClickListener { chooseTypingLanguage(); true }
            }
            if (page == KeyboardPage.SYMBOLS || page == KeyboardPage.MORE) {
                key(nav, if (page == KeyboardPage.SYMBOLS) "#+=" else "123", 0.82f, true) {
                    page = if (page == KeyboardPage.SYMBOLS) KeyboardPage.MORE else KeyboardPage.SYMBOLS
                    rebuildKeys()
                }.apply {
                    if (policy.translate) setOnLongClickListener {
                        page = KeyboardPage.EMOJI
                        rebuildKeys()
                        true
                    }
                }
            } else if (policy.translate && !arabicLetters) {
                key(nav, if (page == KeyboardPage.EMOJI) "ABC" else "☺", 0.72f, true) {
                    page = if (page == KeyboardPage.EMOJI) KeyboardPage.LETTERS else KeyboardPage.EMOJI
                    rebuildKeys()
                }.contentDescription = tr("رموز تعبيرية", "Emoji")
            }
            val spaceLabel = "${language.label} ⇄"
            key(nav, spaceLabel, 2.35f) { type(" ") }.apply {
                contentDescription = tr("مسافة؛ اسحب يمينًا أو يسارًا لتغيير اللغة", "Space; swipe left/right to switch language")
                var startX = 0f
                var swiped = false
                setOnTouchListener { v, ev ->
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            startX = ev.x
                            swiped = false
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (!swiped && kotlin.math.abs(ev.x - startX) > dp(42)) {
                                swiped = true
                                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                cyclePrimaryLanguage()
                                return@setOnTouchListener true
                            }
                        }
                        MotionEvent.ACTION_UP -> {
                            if (swiped) {
                                v.isPressed = false
                                return@setOnTouchListener true
                            }
                        }
                    }
                    false
                }
                setOnLongClickListener { chooseTypingLanguage(); true }
            }
            val special = policy.specialLiteral ?: if (language == KeyboardLanguage.AR) "،" else "."
            key(nav, special, 0.72f, instantDown = true) { type(special) }
            if (arabicLetters) deleteKey(nav, 0.88f)
            key(nav, enterLabel(), 1.12f, true, onClick = ::enter)
        }
        keys.addView(nav)
    }
    private fun deleteKey(row: LinearLayout, weight: Float) {
        key(row, "⌫", weight, true, onClick = ::backspace).apply {
            contentDescription = tr("حذف، اضغط مطولًا للتكرار", "Backspace, hold to repeat")
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        stopRepeating()
                        repeated = false
                        repeatEnabled = true
                        handler.postDelayed(repeatDelete, 365L)
                    }
                    MotionEvent.ACTION_UP -> {
                        val held = repeated
                        stopRepeating()
                        if (held) {
                            v.isPressed = false
                            return@setOnTouchListener true
                        }
                    }
                    MotionEvent.ACTION_MOVE -> if (event.x !in 0f..v.width.toFloat() ||
                        event.y !in 0f..v.height.toFloat()) stopRepeating()
                    MotionEvent.ACTION_CANCEL -> stopRepeating()
                }
                false
            }
        }
    }
    private fun stopRepeating() {
        repeatEnabled = false
        handler.removeCallbacks(repeatDelete)
    }

    private fun type(literal: String) {
        if (!editorActive) return
        if (inDraft) {
            editDraft { draft.append(literal) }
        } else {
            val connection = currentInputConnection ?: return
            val events = if (policy.layout == EditorLayout.RAW && literal.length == 1 && literal[0].code in 32..126)
                runCatching { KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(literal.toCharArray()) }.getOrNull()
                else null
            if (!events.isNullOrEmpty()) {
                runCatching { events.forEach { connection.sendKeyEvent(it) } }
            } else if (runCatching { connection.commitText(literal, 1) }.getOrDefault(false)) {
                selection = false
            }
        }
        if (shift == Shift.ONCE && page == KeyboardPage.LETTERS && literal != " ") {
            shift = Shift.OFF
            if (!updateLettersCaseInPlace()) rebuildKeys()
        }
    }
    private fun backspace() {
        if (!editorActive) return
        if (inDraft) {
            editDraft { draft.backspace() }
            return
        }
        val connection = currentInputConnection ?: return
        runCatching {
            if (selection) {
                // Backspace should delete a selection, not the character preceding it.
                if (connection.commitText("", 1)) selection = false else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            } else if (policy.layout == EditorLayout.RAW ||
                !connection.deleteSurroundingTextInCodePoints(1, 0)) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
        }
    }
    private fun enterLabel(): String = when {
        inDraft -> "↵"
        !currentInputEditorInfo?.actionLabel.isNullOrBlank() && policy.action != EditorInfo.IME_ACTION_NONE ->
            currentInputEditorInfo?.actionLabel.toString()
        else -> when (policy.action) {
            EditorInfo.IME_ACTION_DONE -> tr("تم", "Done")
            EditorInfo.IME_ACTION_NEXT -> tr("التالي", "Next")
            EditorInfo.IME_ACTION_PREVIOUS -> tr("السابق", "Prev")
            EditorInfo.IME_ACTION_SEARCH -> tr("بحث", "Search")
            EditorInfo.IME_ACTION_GO -> tr("اذهب", "Go")
            EditorInfo.IME_ACTION_SEND -> tr("إرسال", "Send")
            else -> "↵"
        }
    }
    private fun enter() {
        if (!editorActive) return
        if (inDraft) {
            editDraft { draft.append("\n") }
            return
        }
        val connection = currentInputConnection ?: return
        runCatching {
            if (policy.action != EditorInfo.IME_ACTION_NONE) {
                connection.performEditorAction(policy.action)
            } else if (policy.layout == EditorLayout.TEXT) {
                connection.commitText("\n", 1)
            } else {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            }
        }
    }

    private inline fun editDraft(change: () -> Unit) {
        if (!inDraft || !policy.translate) return
        change()
        cancelPending()
        notice = ""
        render()
    }
    private fun translationOptions(current: KeyboardTranslationLanguages.Option?) =
        KeyboardTranslationLanguages.options.map { it.label to (it == current) }

    private fun chooseSource() {
        openMenu(sourceButton, listOf(tr("اكتشاف تلقائي", "Auto detect") to (translationSource == null)) +
            translationOptions(translationSource)) { index ->
            translationSource = KeyboardTranslationLanguages.options.getOrNull(index - 1)
            defaults.setSource(translationSource)
            editDraft { draft.invalidate() }
        }
    }

    private fun chooseTarget() {
        openMenu(targetButton, translationOptions(translationTarget)) { index ->
            translationTarget = KeyboardTranslationLanguages.options[index]
            defaults.setTarget(translationTarget)
            editDraft { draft.invalidate() }
        }
    }
    private fun setDraftAction(next: KeyboardDraftAction) {
        if (draftAction == next) return
        draftAction = next
        cancelPending()
        notice = ""
        render()
    }

    private fun translate() {
        if (!inDraft || !policy.translate) return
        val snapshot = draft.snapshot() ?: return
        val connection = currentInputConnection ?: return
        val action = draftAction
        val source = translationSource
        val target = translationTarget
        if (action == KeyboardDraftAction.TRANSLATE && !KeyboardTranslationLanguages.acceptsPair(source, target)) {
            notice = tr("اختر لغتين مختلفتين للترجمة.", "Choose different source and target languages.")
            render()
            return
        }
        val container = (application as PrivaGptApplication).container
        val modelKeys = container.keyStore
        val hasLocalModel = modelKeys.localModelForRole(ModelRole.TRANSLATION).isNotBlank() ||
            modelKeys.selectedLocalModelPath.isNotBlank()
        val canUseCloud = !com.privagpt.mobile.core.privacy.PrivacyFirewall.isBlocked() &&
            modelKeys.activeAiMode != PreferredAiMode.LOCAL_GGUF &&
            (modelKeys.apiKey.isNotBlank() || com.privagpt.mobile.ai.provider.ProviderErrorClassifier.isLocalOrLanUrl(modelKeys.apiBaseUrl)) &&
            (modelKeys.cloudModelForRole(ModelRole.TRANSLATION, modelKeys.apiBaseUrl).isNotBlank() || modelKeys.apiModel.isNotBlank())
        if (!hasLocalModel && !canUseCloud) {
            notice = tr("اختر نموذجاً محلياً أو اضبط مزوّد API في إعدادات بريفا.", "Configure a local model or API provider in PrivaGPT settings.")
            render()
            return
        }
        val effectiveMode = if (hasLocalModel) PreferredAiMode.LOCAL_GGUF else PreferredAiMode.CLOUD_OPENAI
        cancelPending()
        notice = when (action) {
            KeyboardDraftAction.TRANSLATE -> if (effectiveMode == PreferredAiMode.LOCAL_GGUF) {
                tr("جارٍ الترجمة على الجهاز…", "Translating on device…")
            } else tr("جارٍ الترجمة عبر المزوّد…", "Translating via provider…")
            KeyboardDraftAction.REWRITE -> if (effectiveMode == PreferredAiMode.LOCAL_GGUF) {
                tr("جارٍ إعادة الصياغة على الجهاز…", "Rewriting on device…")
            } else tr("جارٍ إعادة الصياغة عبر المزوّد…", "Rewriting via provider…")
            KeyboardDraftAction.SUMMARIZE -> if (effectiveMode == PreferredAiMode.LOCAL_GGUF) {
                tr("جارٍ التلخيص على الجهاز…", "Summarizing on device…")
            } else tr("جارٍ التلخيص عبر المزوّد…", "Summarizing via provider…")
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val output = try {
                withTimeoutOrNull(75_000L) {
                    runDraftAiWithEngine(snapshot.text, action, source, target, effectiveMode)
                }.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ""
            }
            if (!inDraft || !draft.matches(snapshot) || currentInputConnection !== connection) return@launch
            translationJob = null
            if (output.isBlank()) {
                notice = tr("تعذّرت المعالجة. تحقّق من النموذج والإعدادات.", "AI processing failed. Check your model and settings.")
            } else {
                preview = Preview(snapshot, connection, output)
                notice = if (action == KeyboardDraftAction.TRANSLATE && output == snapshot.text) {
                    tr("النتيجة مطابقة للنص. راجع لغتَي المصدر والهدف قبل الإدراج.",
                        "The output matches the input. Check both languages before inserting.")
                } else tr("راجع النتيجة ثم اضغط إدراج.", "Review the result, then tap Insert.")
            }
            render()
            previewScroll.scrollTo(0, 0)
        }
        translationJob = job
        job.start()
        render()
    }
    private suspend fun runDraftAiWithEngine(
        text: String,
        action: KeyboardDraftAction,
        source: KeyboardTranslationLanguages.Option?,
        target: KeyboardTranslationLanguages.Option,
        mode: PreferredAiMode
    ): String {
        val container = (application as PrivaGptApplication).container
        var result = ""
        val tokenAccum = StringBuilder()
        var failed = false
        val cloudUrl = container.keyStore.apiBaseUrl.takeIf { mode == PreferredAiMode.CLOUD_OPENAI }
        val cloudModel = if (mode == PreferredAiMode.CLOUD_OPENAI) {
            container.keyStore.cloudModelForRole(ModelRole.TRANSLATION, container.keyStore.apiBaseUrl)
                .ifBlank { container.keyStore.apiModel }
        } else null
        val prompt = KeyboardDraftPrompt.build(
            text = text,
            action = action,
            sourcePromptName = source?.promptName,
            targetPromptName = target.promptName
        )
        container.orchestrator.runPrompt(
            userPrompt = prompt,
            profile = container.refreshHardwareProfile(),
            includeRag = false,
            includeTools = false,
            modeOverride = mode,
            resetContextBeforeRun = true,
            modelRole = ModelRole.TRANSLATION,
            expectedCloudBaseUrl = cloudUrl,
            expectedCloudModel = cloudModel
        ).collect {
            when (it) {
                is AiStreamEvent.Token -> {
                    tokenAccum.append(it.delta)
                    previewText.text = tokenAccum.toString()
                    previewScroll.visibility = View.VISIBLE
                }
                is AiStreamEvent.Completed -> result = it.fullText.ifBlank { tokenAccum.toString() }.trim()
                is AiStreamEvent.Error -> failed = true
                else -> Unit
            }
        }
        return if (failed || result.length > 8_000) "" else result
    }
    private fun insert() {
        val result = preview ?: return
        if (!inDraft || !policy.translate || !draft.matches(result.snapshot) ||
            currentInputConnection !== result.connection) return
        val replaceChars = seededBeforeCursorChars
        val ok = runCatching {
            result.connection.beginBatchEdit()
            try {
                if (!selection && replaceChars > 0) {
                    result.connection.deleteSurroundingText(replaceChars, 0)
                }
                result.connection.commitText(result.text, 1)
            } finally {
                result.connection.endBatchEdit()
            }
        }.getOrDefault(false)
        if (ok) {
            leaveDraft()
            rebuildKeys()
        } else {
            notice = tr("التطبيق رفض إدراج النص.", "The app rejected insertion.")
            render()
        }
    }
    private fun render() {
        if (!::status.isInitialized) return
        val numeric = policy.layout in setOf(EditorLayout.NUMERIC, EditorLayout.PHONE, EditorLayout.DATETIME)
        layoutButton.isEnabled = editorActive && !numeric
        layoutButton.text = language.label + " ▾"
        layoutButton.contentDescription = tr("لغة الكتابة: ${language.label}", "Typing language: ${language.label}")
        draftToggle.isEnabled = editorActive
        draftToggle.alpha = if (policy.translate) 1f else 0.58f
        draftToggle.text = if (inDraft) tr("إغلاق أدوات AI", "Close AI") else tr("✨ ترجمة • صياغة", "✨ AI Tools")
        draftToggle.contentDescription = if (policy.translate) draftToggle.text else
            tr("أدوات الذكاء غير متاحة لهذا الحقل", "AI tools unavailable for this field")
        tools.visibility = if (inDraft) View.VISIBLE else View.GONE
        languagesRow.visibility = if (draftAction == KeyboardDraftAction.TRANSLATE) View.VISIBLE else View.GONE
        fun styleModeBtn(btn: Button, active: Boolean) {
            btn.alpha = if (active) 1f else 0.65f
            btn.typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        styleModeBtn(modeTranslateBtn, draftAction == KeyboardDraftAction.TRANSLATE)
        styleModeBtn(modeRewriteBtn, draftAction == KeyboardDraftAction.REWRITE)
        styleModeBtn(modeSummarizeBtn, draftAction == KeyboardDraftAction.SUMMARIZE)
        draftText.text = draft.text.ifBlank {
            when (draftAction) {
                KeyboardDraftAction.TRANSLATE -> tr("اكتب أو الصق النص المراد ترجمته", "Type or paste text to translate")
                KeyboardDraftAction.REWRITE -> tr("اكتب أو الصق النص لإعادة صياغته", "Type or paste text to rewrite")
                KeyboardDraftAction.SUMMARIZE -> tr("اكتب أو الصق النص لتلخيصه", "Type or paste text to summarize")
            }
        }
        previewText.text = preview?.text.orEmpty()
        previewScroll.visibility = if (preview == null) View.GONE else View.VISIBLE
        status.text = notice
        status.visibility = if (notice.isBlank()) View.GONE else View.VISIBLE
        val sourceLabel = translationSource?.label ?: tr("تلقائي", "Auto")
        sourceButton.text = tr("من: $sourceLabel ▾", "From: $sourceLabel ▾")
        targetButton.text = tr("إلى: ${translationTarget.label} ▾", "To: ${translationTarget.label} ▾")
        sourceButton.contentDescription = tr("لغة النص الأصلي: $sourceLabel", "Source language: $sourceLabel")
        targetButton.contentDescription = tr("لغة الترجمة: ${translationTarget.label}", "Translation language: ${translationTarget.label}")
        translateButton.text = when (draftAction) {
            KeyboardDraftAction.TRANSLATE -> tr("ترجم", "Translate")
            KeyboardDraftAction.REWRITE -> tr("إعادة صياغة", "Rewrite")
            KeyboardDraftAction.SUMMARIZE -> tr("تلخيص", "Summarize")
        }
        insertButton.text = when (draftAction) {
            KeyboardDraftAction.TRANSLATE -> tr("إدراج الترجمة", "Insert")
            KeyboardDraftAction.REWRITE -> tr("إدراج الصياغة", "Insert")
            KeyboardDraftAction.SUMMARIZE -> tr("إدراج التلخيص", "Insert")
        }
        translateButton.isEnabled = draft.text.isNotBlank() && translationJob == null
        pasteButton.isEnabled = translationJob == null
        insertButton.isEnabled = preview != null
        clearButton.isEnabled = draft.text.isNotEmpty()
        listOf(pasteButton, translateButton, insertButton, clearButton).forEach { it.alpha = if (it.isEnabled) 1f else 0.52f }
    }
}
