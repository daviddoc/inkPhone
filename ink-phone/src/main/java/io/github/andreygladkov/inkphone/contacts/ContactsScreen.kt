package io.github.andreygladkov.inkphone.contacts

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import io.github.andreygladkov.ink.eink.InkStyle
import io.github.andreygladkov.ink.inkPrefs
import io.github.andreygladkov.ink.ui.InkButton
import io.github.andreygladkov.ink.ui.InkEditText
import io.github.andreygladkov.ink.ui.InkPagedList
import io.github.andreygladkov.ink.ui.InkSegments
import io.github.andreygladkov.ink.ui.InkTextView
import io.github.andreygladkov.ink.ui.LetterIndexView
import io.github.andreygladkov.ink.ui.PermissionGate
import io.github.andreygladkov.ink.ui.iconButton
import io.github.andreygladkov.inkphone.R
import io.github.andreygladkov.inkphone.TabScreen
import io.github.andreygladkov.inkphone.settings.ContactLabelsActivity
import io.github.andreygladkov.inkphone.settings.settingsButton
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import io.github.andreygladkov.ink.R as InkR

class ContactsScreen(private val activity: Activity) : LinearLayout(activity), TabScreen {
    private val style = InkStyle.of(activity)
    private val repository = ContactsRepository(activity.contentResolver)
    private val permission = PermissionGate(activity, Manifest.permission.READ_CONTACTS, REQUEST_CONTACTS)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density

    private val search = InkEditText(activity).apply {
        hasUnderline = true
        hint = SpannableString(context.getString(R.string.search_hint)).apply {
            setSpan(RelativeSizeSpan(InkStyle.SECONDARY_SCALE), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val padH = (SEARCH_INSET_DP * resources.displayMetrics.density).roundToInt()
        setPadding(padH, paddingTop, padH, paddingBottom)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = applyQuery()
        })
    }
    private val clear = iconButton(activity, R.drawable.ic_close, activity.getString(R.string.clear_search)).apply {
        visibility = INVISIBLE
        setOnClickListener { search.text = null }
    }
    private val labelBarHost = FrameLayout(activity)
    private val list = InkPagedList(activity)
    private val index = LetterIndexView(activity) { letter -> jumpTo(letter) }
    private val message = InkTextView(activity).apply { gravity = Gravity.CENTER }
    private val action = InkButton(activity).apply { visibility = GONE }
    private val state = LinearLayout(activity).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        visibility = GONE
        setBackgroundColor(style.background)
        val padding = (PADDING_DP * density).roundToInt()
        setPadding(padding, padding, padding, padding)
        addView(message, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(action, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = padding
        })
    }

    private var labels: List<ContactLabel> = emptyList()
    private var selectedLabelId: String? = null
    private var entries: List<ContactEntry> = emptyList()
    private var shown: List<ContactEntry> = emptyList()
    private var loaded = false
    private var shownSignature: List<Pair<ContactSummary, String>> = emptyList()
    private var lastFilterKey: String? = null
    private val reload = Runnable { load() }
    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            mainHandler.removeCallbacks(reload)
            mainHandler.postDelayed(reload, RELOAD_DEBOUNCE_MS)
        }
    }

    init {
        orientation = VERTICAL
        addView(searchBar(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(labelBarHost, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        list.setAside(index, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT).apply {
            topMargin = (INDEX_GAP_DP * density).roundToInt()
        })
        addView(FrameLayout(activity).apply {
            addView(list)
            addView(state)
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        list.onPageShown = { first -> index.current = shown.getOrNull(first)?.letter }
        rebuildLabelBar()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refresh()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        activity.contentResolver.unregisterContentObserver(observer)
        mainHandler.removeCallbacks(reload)
    }

    override fun onResume() = refresh()

    override fun onPermissionsResult() = refresh()

    private fun refresh() {
        rebuildLabelBar()
        if (!permission.isGranted) {
            showPermissionRequest()
            return
        }
        activity.contentResolver.unregisterContentObserver(observer)
        activity.contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
        load()
    }

    private fun activeLabel(): ContactLabel? =
        selectedLabelId?.let { id -> labels.firstOrNull { it.id == id } }

    private fun rebuildLabelBar() {
        val loadedLabels = ContactLabelStore.load(activity).filter { it.name.isNotBlank() }
        val prefs = activity.inkPrefs()
        val storedId = ContactLabelStore.selectedFilterId(prefs)
        val validId = storedId?.takeIf { id -> loadedLabels.any { it.id == id } }
        if (storedId != validId) ContactLabelStore.setSelectedFilterId(prefs, validId)
        labels = loadedLabels
        selectedLabelId = validId

        val visible = loadedLabels.isNotEmpty()
        labelBarHost.visibility = if (visible) VISIBLE else GONE
        labelBarHost.removeAllViews()
        if (!visible) return

        val options = buildList<Pair<String?, String>> {
            add(null to activity.getString(R.string.label_all))
            loadedLabels.forEach { add(it.id to it.name) }
        }
        val selectedIndex = options.indexOfFirst { it.first == selectedLabelId }.coerceAtLeast(0)

        if (options.size <= MAX_UNIFIED_SEGMENTS) {
            val segments = InkSegments.ofLabels(activity, options.map { it.second }, selectedIndex) { idx ->
                selectLabel(options[idx].first)
            }
            labelBarHost.addView(segments, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        } else {
            val gap = (LABEL_GAP_DP * density).roundToInt()
            val vertical = (LABEL_PAD_V_DP * density).roundToInt()
            val horizontalPad = (LABEL_BTN_PAD_H_DP * density).roundToInt()
            val row = LinearLayout(activity).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(gap, vertical, gap, vertical)
            }
            options.forEachIndexed { idx, (id, title) ->
                val selected = id == selectedLabelId
                val button = InkButton(activity).apply {
                    text = title
                    textScale = InkStyle.SECONDARY_SCALE
                    isBold = selected
                    isFillRounded = true
                    isBordered = true
                    isSelected = selected
                    maxLines = 1
                    minHeight = (LABEL_HEIGHT_DP * density).roundToInt()
                    setPadding(horizontalPad, 0, horizontalPad, 0)
                    stateDescription = if (selected) context.getString(InkR.string.selected) else null
                    setOnClickListener { selectLabel(id) }
                }
                row.addView(button, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    if (idx > 0) marginStart = gap
                })
            }
            val scroll = HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = OVER_SCROLL_NEVER
                addView(row, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            }
            labelBarHost.addView(scroll, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
    }

    private fun selectLabel(id: String?) {
        if (selectedLabelId == id) return
        selectedLabelId = id
        ContactLabelStore.setSelectedFilterId(activity.inkPrefs(), id)
        rebuildLabelBar()
        load()
    }

    private fun load() {
        val active = activeLabel()
        val baseOptions = ContactListOptions.from(activity.inkPrefs())
        val options = if (active != null) baseOptions.copy(requiredAccounts = active.accounts) else baseOptions
        val filterKey = active?.id ?: ""
        loader.execute {
            val built = ContactList.build(repository.loadSummaries(), options)
            val signature = built.map { it.contact to it.displayName }
            mainHandler.post {
                if (loaded && signature == shownSignature && filterKey == lastFilterKey) return@post
                shownSignature = signature
                lastFilterKey = filterKey
                entries = built
                loaded = true
                applyQuery()
            }
        }
    }

    private fun applyQuery() {
        val query = search.text.toString()
        clear.visibility = if (query.isEmpty()) INVISIBLE else VISIBLE
        if (!loaded) return
        val anchorId = shown.getOrNull(list.firstPosition)?.contact?.id
        val previous = shown
        shown = ContactList.search(entries, query)
        val position = if (previous.size == shown.size) shown.indexOfFirst { it.contact.id == anchorId }.coerceAtLeast(0) else 0
        index.letters = ContactList.letters(shown)
        list.setAdapter(adapter(shown), position)
        val active = activeLabel()
        when {
            shown.isNotEmpty() -> state.visibility = GONE
            query.isNotEmpty() -> showMessage(R.string.search_empty)
            active != null && active.accounts.isEmpty() -> showConfigureLabels()
            else -> showMessage(R.string.contacts_empty)
        }
    }

    private fun jumpTo(letter: String) {
        val position = shown.indexOfFirst { it.letter == letter }
        if (position >= 0) list.showPageStartingAt(position)
    }

    private fun adapter(items: List<ContactEntry>) = object : InkPagedList.Adapter {
        override val count = items.size
        override fun itemId(position: Int) = items[position].contact.id
        override fun createView(position: Int): View = InkButton(activity).apply {
            val entry = items[position]
            text = entry.displayName
            isBordered = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setOnClickListener { activity.startActivity(ContactCardActivity.intent(activity, entry.contact.id)) }
        }
    }

    private fun searchBar() = LinearLayout(activity).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val padV = (SEARCH_BAR_PAD_V_DP * density).roundToInt()
        setPadding((SEARCH_BAR_PAD_START_DP * density).roundToInt(), padV, (SEARCH_BAR_PAD_END_DP * density).roundToInt(), padV)
        addView(search, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(clear)
        addView(iconButton(activity, R.drawable.ic_add, activity.getString(R.string.contact_new)).apply {
            setOnClickListener {
                val preferred = activeLabel()?.accounts?.firstOrNull()
                activity.startActivity(ContactEditActivity.intentForNew(activity, preferredAccount = preferred))
            }
        })
        addView(settingsButton(activity))
    }

    private fun showMessage(text: Int) {
        state.visibility = VISIBLE
        message.setText(text)
        action.visibility = GONE
    }

    private fun showConfigureLabels() {
        state.visibility = VISIBLE
        message.setText(R.string.contact_label_empty_accounts)
        action.visibility = VISIBLE
        action.setText(R.string.settings_contact_labels)
        action.setOnClickListener {
            activity.startActivity(Intent(activity, ContactLabelsActivity::class.java))
        }
    }

    private fun showPermissionRequest() {
        state.visibility = VISIBLE
        message.setText(R.string.contacts_permission_rationale)
        action.visibility = VISIBLE
        permission.bind(action)
    }

    companion object {
        const val REQUEST_CONTACTS = 1
        private const val PADDING_DP = 24f
        private const val INDEX_GAP_DP = 8f
        private const val SEARCH_INSET_DP = 4f
        private const val SEARCH_BAR_PAD_START_DP = 16f
        private const val SEARCH_BAR_PAD_END_DP = 4f
        private const val SEARCH_BAR_PAD_V_DP = 4f
        private const val MAX_UNIFIED_SEGMENTS = 4
        private const val LABEL_GAP_DP = 8f
        private const val LABEL_PAD_V_DP = 6f
        private const val LABEL_BTN_PAD_H_DP = 14f
        private const val LABEL_HEIGHT_DP = 44f
        private const val RELOAD_DEBOUNCE_MS = 500L
        private val loader = Executors.newSingleThreadExecutor()
    }
}
