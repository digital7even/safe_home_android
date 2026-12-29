package de.digital7even.safehome.ui

import android.content.Context
import de.digital7even.safehome.R

/**
 * Name des Hauptbereichs, wie in Safe Home gewählt (ab Integration 1.32.0): „house“, „apartment“ oder ein eigener Name.
 * Ältere Versionen nennen keinen Namen – dann „Haus“.
 */
object MainArea {
    const val HOUSE = "house"
    const val APARTMENT = "apartment"

    private fun pick(ctx: Context, area: String?, house: Int, apartment: Int, own: (String) -> String): String = when {
        area.isNullOrBlank() || area == HOUSE -> ctx.getString(house)
        area == APARTMENT -> ctx.getString(apartment)
        else -> own(area)
    }

    /** „Haus“, „Wohnung“ */
    fun name(ctx: Context, area: String?) = pick(ctx, area, R.string.area_house, R.string.area_apartment) { it }

    /** „Schaltet mit dem Haus mit“ */
    fun follows(ctx: Context, area: String?) =
        pick(ctx, area, R.string.zone_with_house, R.string.zone_with_apartment) { ctx.getString(R.string.zone_with_own, it) }

    /** „Einbruch im Haus“ */
    fun breakIn(ctx: Context, area: String?) =
        pick(ctx, area, R.string.ev_alarm_house, R.string.ev_alarm_apartment) { ctx.getString(R.string.ev_alarm_own, it) }

    /** „Warnton nur, wenn das Haus steht auf“ */
    fun toneModes(ctx: Context, area: String?) =
        pick(ctx, area, R.string.fine_modes_house, R.string.fine_modes_apartment) { ctx.getString(R.string.fine_modes_own, it) }
}
