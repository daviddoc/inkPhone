package io.github.andreygladkov.inkcalendar.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import io.github.andreygladkov.ink.haptics.HapticChannel
import io.github.andreygladkov.ink.ui.InkPagedActivity
import io.github.andreygladkov.ink.ui.InkPagedItems
import io.github.andreygladkov.ink.ui.InkSettings
import io.github.andreygladkov.ink.ui.InkSwitchRow
import io.github.andreygladkov.inkcalendar.R
import io.github.andreygladkov.inkcalendar.events.CalendarInfo
import io.github.andreygladkov.inkcalendar.events.EventStore
import io.github.andreygladkov.inkcalendar.events.EventWriter
import io.github.andreygladkov.inkcalendar.remind.Reminders
import io.github.andreygladkov.inkcalendar.widget.WidgetUpdater
import io.github.andreygladkov.ink.R as InkR

class SettingsActivity : InkPagedActivity() {
    override fun headerTitle(): String = getString(InkR.string.settings)

    override fun outsideState(): Any = calendars()

    override fun InkPagedItems.build() {
        val activity = this@SettingsActivity
        val calendars = calendars()
        section(getString(R.string.settings_calendars))
        if (calendars.isEmpty()) item { InkSettings.hint(activity, getString(R.string.no_calendars)) }
        val hidden = EventStore.hidden(activity)
        calendars.forEach { calendar ->
            val syncAccount = calendar.syncLabel(activity)
            item {
                InkSwitchRow(
                    context = activity,
                    title = calendar.name,
                    initialChecked = calendar.id !in hidden,
                    subtitle = syncAccount,
                ) { shown -> show(calendar, shown) }
            }
        }
        val writable = calendars.filter { it.writable }
        if (writable.size > 1) {
            section(getString(R.string.settings_new_events))
            val current = EventWriter.defaultCalendar(activity, writable)?.id
            writable.forEach { calendar ->
                val selected = calendar.id == current
                item {
                    InkSettings.valueRow(
                        context = activity,
                        title = calendar.name,
                        value = if (selected) "●" else "○",
                        subtitle = calendar.syncLabel(activity),
                    ) {
                        EventWriter.setDefaultCalendar(activity, calendar.id)
                        rebuild()
                    }
                }
            }
        }
        section(getString(R.string.event_reminders))
        item {
            InkSettings.onOff(
                activity = activity,
                title = R.string.settings_reminders,
                current = Reminders.isOn(activity),
                subtitle = getString(R.string.reminders_hint),
            ) { Reminders.setOn(activity, it) }
        }
        section(getString(InkR.string.settings_display))
        listOf(InkSettings::textSize, InkSettings::weight, InkSettings::lists, InkSettings::cornerRadius, InkSettings::colors)
            .forEach { item { it(activity) } }
        InkSettings.addHaptics(activity, this, listOf(HapticChannel.BUTTONS to getString(InkR.string.settings_haptic_buttons)))
        InkSettings.addAbout(activity, this, AboutActivity::class.java)
    }

    private fun calendars(): List<CalendarInfo> =
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) EventStore.of(this).calendars() else emptyList()

    private fun show(calendar: CalendarInfo, shown: Boolean) {
        EventStore.setShown(this, calendar.id, shown)
        WidgetUpdater.updateAllInBackground(this)
    }

    companion object {
        fun intent(context: Context) = Intent(context, SettingsActivity::class.java)
    }
}
