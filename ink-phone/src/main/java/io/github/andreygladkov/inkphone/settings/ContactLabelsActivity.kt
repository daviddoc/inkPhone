package io.github.andreygladkov.inkphone.settings

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import io.github.andreygladkov.ink.eink.InkStyle
import io.github.andreygladkov.ink.ui.InkButton
import io.github.andreygladkov.ink.ui.InkEditText
import io.github.andreygladkov.ink.ui.InkPagedActivity
import io.github.andreygladkov.ink.ui.InkPagedItems
import io.github.andreygladkov.ink.ui.InkSwitchRow
import io.github.andreygladkov.ink.ui.InkTextView
import io.github.andreygladkov.inkphone.R
import io.github.andreygladkov.inkphone.canReadContacts
import io.github.andreygladkov.inkphone.contacts.AccountLabels
import io.github.andreygladkov.inkphone.contacts.AccountRef
import io.github.andreygladkov.inkphone.contacts.ContactLabel
import io.github.andreygladkov.inkphone.contacts.ContactLabelStore
import kotlin.math.roundToInt

class ContactLabelsActivity : InkPagedActivity() {
    private val nameDrafts = mutableMapOf<String, String>()
    private var newLabelDraft = ""

    override fun headerTitle(): String = getString(R.string.contact_labels_title)

    override fun outsideState() = canReadContacts()

    override fun InkPagedItems.build() {
        val activity = this@ContactLabelsActivity
        val labels = ContactLabelStore.load(activity)
        val accounts = ContactLabelStore.availableAccounts(activity)
        val accountLabels = AccountLabels(activity)

        labels.forEach { label ->
            section(label.name.ifBlank { getString(R.string.contact_label_name_hint) })
            item { nameField(label) }
            item {
                InkTextView(activity).apply {
                    setText(R.string.contact_label_accounts_hint)
                    textScale = InkStyle.SECONDARY_SCALE
                    setPadding(0, gap() * 2, 0, 0)
                }
            }
            if (accounts.isEmpty()) {
                item {
                    InkTextView(activity).apply {
                        setText(R.string.contact_labels_no_accounts)
                        textScale = InkStyle.SECONDARY_SCALE
                        setPadding(0, gap(), 0, 0)
                    }
                }
            } else {
                accounts.forEach { account ->
                    item {
                        accountToggle(label.id, account, accountLabels.label(account))
                    }
                }
            }
            item { deleteButton(label.id) }
        }

        section(getString(R.string.contact_label_add))
        item { newLabelField() }
        item { addLabelButton() }
    }

    private fun nameField(label: ContactLabel) = InkEditText(this).apply {
        isBordered = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        hint = getString(R.string.contact_label_name_hint)
        contentDescription = getString(R.string.contact_label_name_hint)
        setText(nameDrafts[label.id] ?: label.name)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val value = s.toString()
                nameDrafts[label.id] = value
                ContactLabelStore.rename(this@ContactLabelsActivity, label.id, value)
            }
        })
        layoutParams = rowParams()
    }

    private fun accountToggle(labelId: String, account: AccountRef, title: String): InkSwitchRow {
        val assigned = ContactLabelStore.load(this)
            .firstOrNull { it.id == labelId }
            ?.accounts
            ?.contains(account) == true
        return InkSwitchRow(
            context = this,
            title = title,
            initialChecked = assigned,
        ) {
            ContactLabelStore.toggleAccount(this, labelId, account)
        }
    }

    private fun deleteButton(labelId: String) = InkButton(this).apply {
        var armed = false
        setText(R.string.contact_label_delete)
        textScale = InkStyle.SECONDARY_SCALE
        icon = R.drawable.ic_delete
        iconPosition = InkButton.IconPosition.START
        iconSizeDp = ICON_DP
        setOnClickListener {
            if (armed) {
                nameDrafts.remove(labelId)
                ContactLabelStore.delete(this@ContactLabelsActivity, labelId)
                rebuild()
            } else {
                armed = true
                setText(R.string.contact_label_delete_confirm)
            }
        }
        layoutParams = rowParams()
    }

    private fun newLabelField() = InkEditText(this).apply {
        isBordered = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        hint = getString(R.string.contact_label_name_hint)
        contentDescription = getString(R.string.contact_label_name_hint)
        setText(newLabelDraft)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                newLabelDraft = s.toString()
            }
        })
        layoutParams = rowParams()
    }

    private fun addLabelButton() = InkButton(this).apply {
        setText(R.string.contact_label_add)
        icon = R.drawable.ic_add
        iconPosition = InkButton.IconPosition.START
        iconSizeDp = ICON_DP
        setOnClickListener {
            val created = ContactLabelStore.add(this@ContactLabelsActivity, newLabelDraft)
            if (created != null) {
                newLabelDraft = ""
                rebuild()
            }
        }
        layoutParams = rowParams()
    }

    private fun rowParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply {
        topMargin = gap()
    }

    private fun gap() = (GAP_DP * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val ICON_DP = 20f
        const val GAP_DP = 8f
    }
}
