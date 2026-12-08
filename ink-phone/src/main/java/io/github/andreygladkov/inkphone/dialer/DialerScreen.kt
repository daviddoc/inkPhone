package io.github.andreygladkov.inkphone.dialer

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Resources
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import androidx.core.content.edit
import io.github.andreygladkov.ink.eink.InkStyle
import io.github.andreygladkov.ink.eink.StemFit
import io.github.andreygladkov.ink.inkPrefs
import io.github.andreygladkov.ink.ui.DottedDrawable
import io.github.andreygladkov.ink.ui.InkButton
import io.github.andreygladkov.ink.ui.InkTextView
import io.github.andreygladkov.ink.ui.twoLines
import io.github.andreygladkov.inkphone.R
import io.github.andreygladkov.inkphone.TabScreen
import io.github.andreygladkov.inkphone.call.CallLauncher
import io.github.andreygladkov.inkphone.contacts.ContactEntry
import io.github.andreygladkov.inkphone.contacts.ContactList
import io.github.andreygladkov.inkphone.contacts.ContactListOptions
import io.github.andreygladkov.inkphone.contacts.ContactsRepository
import io.github.andreygladkov.inkphone.favorites.SpeedDial
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

class DialerScreen(private val activity: Activity) : LinearLayout(activity), TabScreen {
    private val main = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density
    private val number = StringBuilder()
    private var contacts: List<ContactEntry> = emptyList()
    private var tones: ToneGenerator? = null
    private var syncing = false

    private val numberView = DialerInput(activity).apply {
        val style = InkStyle.of(activity)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, style.textSizeSp * numberScale(activity.inkPrefs()))
        paint.isAntiAlias = false
        typeface = StemFit.typeface(textSize, maxOf(style.weight, InkStyle.BOLD_WEIGHT))
        setTextColor(style.foreground)
        setHintTextColor(style.foreground)
        background = null
        includeFontPadding = false
        gravity = Gravity.CENTER
        isSingleLine = true
        maxLines = 1
        minHeight = dp(InkButton.MIN_HEIGHT_DP)
        isFocusable = true
        isFocusableInTouchMode = true
        isLongClickable = true
        isCursorVisible = false
        inputType = InputType.TYPE_CLASS_PHONE
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        contentDescription = context.getString(R.string.dialer_number_hint)
        setOnEditorActionListener { _, actionId, event ->
            val isDone = actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEND ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isDone) {
                hideKeyboard()
                true
            } else {
                false
            }
        }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (syncing) return
                number.setLength(0)
                number.append(s?.toString().orEmpty())
                updateAfterNumberChange()
            }
        })
    }
    private val pasteButton = InkButton(activity).apply {
        icon = R.drawable.ic_paste
        contentDescription = context.getString(R.string.paste)
        isBordered = false
        setOnClickListener { pasteFromClipboard(replaceWhenUnfocused = true) }
    }
    private val backspace = InkButton(activity).apply {
        icon = R.drawable.ic_backspace
        contentDescription = context.getString(R.string.delete)
        isBordered = false
        setOnClickListener { deleteAtCursor() }
        setOnLongClickListener {
            setNumber("")
            true
        }
    }
    private val suggestions = LinearLayout(activity).apply { orientation = VERTICAL }
    private val dialPad = DialPad(activity, keypadListener())
    private val banner = LinearLayout(activity).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        val padding = dp(GAP_DP * 2)
        setPadding(padding, padding, padding, padding)
        addView(InkTextView(activity).apply {
            setText(R.string.default_dialer_rationale)
            textScale = InkStyle.SECONDARY_SCALE
            gravity = Gravity.CENTER
        })
        addView(InkButton(activity).apply {
            setText(R.string.make_default)
            setOnClickListener { CallLauncher.requestDefaultDialer(activity) }
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(GAP_DP)
        })
    }

    init {
        orientation = VERTICAL
        isFocusable = true
        isFocusableInTouchMode = true
        descendantFocusability = FOCUS_BEFORE_DESCENDANTS
        val gap = dp(GAP_DP)
        setPadding(gap, gap, gap, gap * 2)
        addView(banner, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(suggestions, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(View(activity).apply { setBackgroundColor(InkStyle.of(activity).foreground) },
            LayoutParams(LayoutParams.MATCH_PARENT, dp(InkStyle.LINE_DP).coerceAtLeast(1)))
        addView(LinearLayout(activity).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(pasteButton)
            addView(numberView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(backspace)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(GAP_DP) })
        addView(dialPad, LayoutParams(LayoutParams.MATCH_PARENT, dp(KEYPAD_HEIGHT_DP)))
        addView(InkButton(activity).apply {
            setText(R.string.call)
            icon = R.drawable.ic_call
            iconPosition = InkButton.IconPosition.START
            iconSizeDp = CALL_ICON_DP
            setOnClickListener {
                if (number.isNotEmpty()) {
                    hideKeyboard()
                    CallLauncher.call(activity, number.toString())
                }
            }
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = gap })
        setOnApplyWindowInsetsListener { _, insets ->
            val imeVisible = insets.isVisible(WindowInsets.Type.ime())
            dialPad.visibility = if (imeVisible) GONE else VISIBLE
            insets
        }
        updateKeypadLetters()
        render()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refresh()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        hideKeyboard()
        tones?.release()
        tones = null
    }

    override fun onResume() = refresh()

    override fun onPermissionsResult() = refresh()

    fun setNumber(value: String) {
        number.setLength(0)
        number.append(value)
        render(cursor = number.length)
    }

    private fun refresh() {
        val isDefault = CallLauncher.isDefaultDialer(activity)
        banner.visibility = if (isDefault) GONE else VISIBLE
        suggestions.visibility = if (isDefault) VISIBLE else GONE
        updateKeypadLetters()
        if (activity.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return
        val options = ContactListOptions.from(activity.inkPrefs()).copy(onlyWithPhone = true)
        val repository = ContactsRepository(activity.contentResolver)
        loader.execute {
            val loaded = ContactList.build(repository.loadSummaries(), options)
            main.post {
                contacts = loaded
                updateKeypadLetters()
                renderSuggestions()
            }
        }
    }

    private fun updateKeypadLetters() {
        val systemLocales = Resources.getSystem().configuration.locales.let { list -> (0 until list.size()).map(list::get) }
        dialPad.showsCyrillic = KeypadLetters.from(activity.inkPrefs()).showsCyrillic(systemLocales, contacts.map { it.displayName })
    }

    private fun keypadListener() = object : DialPad.Listener {
        override fun onKeyDown(key: Char) {
            playTone(key)
            insertText(key.toString())
        }

        override fun onKeyUp(key: Char) {
            tones?.stopTone()
        }

        override fun onKeyLongPress(key: Char): Boolean = when (key) {
            '0' -> {
                replaceLastTypedWithPlus()
                true
            }
            '1' -> {
                if (number.toString() == "1") {
                    setNumber("")
                    CallLauncher.callVoicemail(activity)
                }
                true
            }
            in SpeedDial.KEYS -> {
                if (number.toString() == key.toString()) speedDial(key)
                true
            }
            else -> false
        }
    }

    private fun speedDial(key: Char) {
        val assigned = SpeedDial(activity.inkPrefs()).numberFor(key)
        setNumber("")
        if (assigned != null) {
            CallLauncher.call(activity, assigned)
        } else {
            suggestions.removeAllViews()
            suggestions.addView(InkTextView(activity).apply {
                text = context.getString(R.string.speed_dial_not_set, key.toString())
                textScale = InkStyle.SECONDARY_SCALE
                gravity = Gravity.CENTER
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
    }

    private fun insertText(text: String) {
        if (text.isEmpty()) return
        val (start, end) = activeSelection()
        number.replace(start, end, text)
        render(cursor = start + text.length)
    }

    private fun replaceLastTypedWithPlus() {
        if (number.isEmpty()) return
        val (start, end) = activeSelection()
        val index = (if (start == end) start - 1 else start).coerceIn(0, number.lastIndex)
        number.setCharAt(index, '+')
        render(cursor = index + 1)
    }

    private fun deleteAtCursor() {
        if (number.isEmpty()) return
        val (start, end) = activeSelection()
        val nextCursor = when {
            start != end -> {
                number.delete(start, end)
                start
            }
            start > 0 -> {
                number.deleteCharAt(start - 1)
                start - 1
            }
            else -> 0
        }
        render(cursor = nextCursor)
    }

    private fun activeSelection(): Pair<Int, Int> {
        val len = number.length
        if (!numberView.hasFocus()) return len to len
        val rawStart = numberView.selectionStart
        val rawEnd = numberView.selectionEnd
        if (rawStart < 0 || rawEnd < 0) return len to len
        val start = minOf(rawStart, rawEnd).coerceIn(0, len)
        val end = maxOf(rawStart, rawEnd).coerceIn(0, len)
        return start to end
    }

    private fun pasteFromClipboard(replaceWhenUnfocused: Boolean): Boolean {
        val clipText = readClipboardText() ?: return false
        val cleaned = sanitizeDialInput(clipText)
        if (cleaned.isEmpty()) return false
        if (replaceWhenUnfocused && !numberView.hasFocus()) {
            setNumber(cleaned)
        } else {
            insertText(cleaned)
        }
        return true
    }

    private fun readClipboardText(): CharSequence? = runCatching {
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = clipboard.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        clip.getItemAt(0).coerceToText(activity)
    }.getOrNull()

    private fun hideKeyboard() {
        numberView.clearFocus()
        runCatching {
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(windowToken, 0)
        }
    }

    private fun render(cursor: Int = number.length) {
        val text = number.toString()
        syncing = true
        numberView.setText(text)
        val clamped = cursor.coerceIn(0, text.length)
        if (numberView.hasFocus()) numberView.setSelection(clamped)
        syncing = false
        updateAfterNumberChange()
    }

    private fun updateAfterNumberChange() {
        backspace.visibility = if (number.isEmpty()) INVISIBLE else VISIBLE
        renderSuggestions()
    }

    private fun renderSuggestions() {
        suggestions.removeAllViews()
        if (number.isEmpty() || suggestions.visibility != VISIBLE || !isAttachedToWindow) return
        if (suggestions.height == 0) {
            suggestions.post { renderSuggestions() }
            return
        }
        var used = 0
        val query = number.toString()
        val matched = if (query.any(Char::isLetter)) {
            ContactList.search(contacts, query).mapNotNull { entry ->
                entry.contact.numbers.firstOrNull()?.let { Suggestion(entry, it) }
            }
        } else {
            T9.suggest(query, contacts)
        }
        matched.take(MAX_SUGGESTIONS).forEachIndexed { index, suggestion ->
            val divider = if (index > 0) View(activity).apply { background = DottedDrawable(context) } else null
            val row = suggestionRow(suggestion)
            row.measure(
                MeasureSpec.makeMeasureSpec(suggestions.width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            )
            val dividerHeight = divider?.background?.intrinsicHeight ?: 0
            if (used + dividerHeight + row.measuredHeight > suggestions.height) return
            used += dividerHeight + row.measuredHeight
            divider?.let { suggestions.addView(it, LayoutParams(LayoutParams.MATCH_PARENT, dividerHeight)) }
            suggestions.addView(row)
        }
    }

    private fun suggestionRow(suggestion: Suggestion) = InkButton(activity).apply {
        text = twoLines(suggestion.entry.displayName, suggestion.number)
        isBordered = false
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        minHeight = 0
        val vertical = dp(SUGGESTION_PADDING_DP)
        setPadding(paddingLeft, vertical, paddingRight, vertical)
        setOnClickListener { setNumber(suggestion.number) }
    }

    private fun playTone(key: Char) {
        if (Settings.System.getInt(activity.contentResolver, Settings.System.DTMF_TONE_WHEN_DIALING, 1) == 0) return
        val tone = TONES[key] ?: return
        val generator = tones ?: runCatching { ToneGenerator(AudioManager.STREAM_DTMF, TONE_VOLUME) }.getOrNull()?.also { tones = it }
        generator?.startTone(tone, TONE_MS)
    }

    private fun dp(value: Float) = (value * density).roundToInt()

    private inner class DialerInput(context: Context) : EditText(context) {
        override fun isSuggestionsEnabled(): Boolean = false

        override fun onTextContextMenuItem(id: Int): Boolean {
            if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) {
                if (pasteFromClipboard(replaceWhenUnfocused = false)) return true
            }
            return super.onTextContextMenuItem(id)
        }
    }

    companion object {
        const val PREF_NUMBER_SCALE = "dialer_number_scale"
        const val DEFAULT_NUMBER_SCALE = InkStyle.DISPLAY_SCALE
        val NUMBER_SCALES = listOf(DEFAULT_NUMBER_SCALE, 1.75f, 2f)
        private const val LEGACY_PREF_NUMBER_SIZE_SP = "dialer_number_size_sp"

        fun sanitizeDialInput(raw: CharSequence): String = buildString {
            for (ch in raw) {
                when {
                    ch in '0'..'9' || ch in "+*#,;-()" -> append(ch)
                    ch.isWhitespace() || ch == '.' -> if (isNotEmpty() && last() != ' ') append(' ')
                }
            }
        }.trim()

        fun numberScale(prefs: SharedPreferences): Float {
            if (prefs.contains(PREF_NUMBER_SCALE)) return prefs.getFloat(PREF_NUMBER_SCALE, DEFAULT_NUMBER_SCALE)
            if (!prefs.contains(LEGACY_PREF_NUMBER_SIZE_SP)) return DEFAULT_NUMBER_SCALE
            val legacy = prefs.getFloat(LEGACY_PREF_NUMBER_SIZE_SP, 0f) / InkStyle.from(prefs).textSizeSp
            return NUMBER_SCALES.minBy { abs(it - legacy) }
        }

        fun saveNumberScale(prefs: SharedPreferences, scale: Float) = prefs.edit {
            putFloat(PREF_NUMBER_SCALE, scale)
            remove(LEGACY_PREF_NUMBER_SIZE_SP)
        }

        private const val GAP_DP = 8f
        private const val KEYPAD_HEIGHT_DP = 240f
        private const val CALL_ICON_DP = 24f
        private const val SUGGESTION_PADDING_DP = 8f
        private const val MAX_SUGGESTIONS = 4
        private const val TONE_VOLUME = 80
        private const val TONE_MS = 150
        private val TONES = mapOf(
            '0' to ToneGenerator.TONE_DTMF_0, '1' to ToneGenerator.TONE_DTMF_1, '2' to ToneGenerator.TONE_DTMF_2,
            '3' to ToneGenerator.TONE_DTMF_3, '4' to ToneGenerator.TONE_DTMF_4, '5' to ToneGenerator.TONE_DTMF_5,
            '6' to ToneGenerator.TONE_DTMF_6, '7' to ToneGenerator.TONE_DTMF_7, '8' to ToneGenerator.TONE_DTMF_8,
            '9' to ToneGenerator.TONE_DTMF_9, '*' to ToneGenerator.TONE_DTMF_S, '#' to ToneGenerator.TONE_DTMF_P,
        )
        private val loader = Executors.newSingleThreadExecutor()
    }
}
