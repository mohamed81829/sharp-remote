package com.mohamed.tvhelper

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads the TV's own channel database (TvContract.Channels) and opens
 * channels / tuner setup through public Android TV APIs only.
 *
 * There is no public API to add a satellite transponder/frequency:
 * that lives in the vendor tuner input's setup activity. openTuning()
 * opens that setup screen (or channel settings) and says so honestly;
 * it never claims a frequency was entered automatically.
 */
object ChannelStore {

    data class ReadResult(
        val channels: List<ChannelCatalog.ChannelInfo>,
        val error: String? = null
    )

    fun read(context: Context): ReadResult {
        val projection = arrayOf(
            TvContract.Channels._ID,
            TvContract.Channels.COLUMN_DISPLAY_NAME,
            TvContract.Channels.COLUMN_DISPLAY_NUMBER,
            TvContract.Channels.COLUMN_INPUT_ID,
            TvContract.Channels.COLUMN_TYPE,
            TvContract.Channels.COLUMN_BROWSABLE
        )
        return try {
            val channels = mutableListOf<ChannelCatalog.ChannelInfo>()
            context.contentResolver.query(
                TvContract.Channels.CONTENT_URI, projection, null, null, null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(TvContract.Channels._ID)
                val nameIdx = cursor.getColumnIndex(TvContract.Channels.COLUMN_DISPLAY_NAME)
                val numberIdx = cursor.getColumnIndex(TvContract.Channels.COLUMN_DISPLAY_NUMBER)
                val inputIdx = cursor.getColumnIndex(TvContract.Channels.COLUMN_INPUT_ID)
                val typeIdx = cursor.getColumnIndex(TvContract.Channels.COLUMN_TYPE)
                val browsableIdx = cursor.getColumnIndex(TvContract.Channels.COLUMN_BROWSABLE)
                while (cursor.moveToNext()) {
                    if (idIdx < 0 || nameIdx < 0 || inputIdx < 0) continue
                    channels += ChannelCatalog.ChannelInfo(
                        id = cursor.getLong(idIdx),
                        displayName = cursor.getString(nameIdx).orEmpty(),
                        displayNumber = if (numberIdx >= 0) cursor.getString(numberIdx).orEmpty() else "",
                        inputId = cursor.getString(inputIdx).orEmpty(),
                        type = if (typeIdx >= 0) cursor.getString(typeIdx).orEmpty() else "",
                        browsable = browsableIdx < 0 || cursor.getInt(browsableIdx) != 0
                    )
                }
            }
            ReadResult(channels)
        } catch (e: SecurityException) {
            ReadResult(emptyList(), "channel read denied: ${e.message}")
        } catch (e: Exception) {
            ReadResult(emptyList(), "channel read failed: ${e.message}")
        }
    }

    fun channelsJson(context: Context): JSONObject {
        val result = read(context)
        val array = JSONArray()
        for (channel in result.channels.sortedWith(
            compareBy({ it.displayNumber.toIntOrNull() ?: Int.MAX_VALUE }, { it.displayName.lowercase() })
        )) {
            array.put(
                JSONObject()
                    .put("id", channel.id)
                    .put("name", channel.displayName)
                    .put("number", channel.displayNumber)
                    .put("inputId", channel.inputId)
                    .put("type", channel.type)
                    .put("browsable", channel.browsable)
            )
        }
        return JSONObject()
            .put("ok", result.error == null)
            .put("count", result.channels.size)
            .put("channels", array)
            .apply { if (result.error != null) put("error", result.error) }
    }

    /**
     * Opens [query] by name in ChannelActivity (TvView). Returns
     * (ok, detail); detail always carries status=confirmed|failed|unknown.
     * "unknown" means the tune was started and only the TvView callback
     * (or Mohamed's eyes) can confirm picture; never claim more.
     */
    fun openByName(context: Context, query: String): Pair<Boolean, String> {
        val clean = query.trim()
        if (clean.isEmpty() || clean.length > 80 || clean.any { it.isISOControl() }) {
            return false to "status=failed invalid channel name"
        }
        val read = read(context)
        if (read.error != null) return false to "status=failed ${read.error}"
        if (read.channels.isEmpty()) {
            return false to "status=failed no channels in TvContract (tuner may keep its own database)"
        }
        return when (val match = ChannelCatalog.match(read.channels, clean)) {
            is ChannelCatalog.Match.Found -> {
                val channel = match.channel
                val intent = Intent(context, ChannelActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(ChannelActivity.EXTRA_INPUT_ID, channel.inputId)
                    .putExtra(ChannelActivity.EXTRA_CHANNEL_ID, channel.id)
                    .putExtra(ChannelActivity.EXTRA_CHANNEL_NAME, channel.displayName)
                try {
                    context.startActivity(intent)
                    true to "status=unknown tuning ${channel.displayName} " +
                        "(number=${channel.displayNumber} id=${channel.id}); awaiting TvView callback"
                } catch (e: Exception) {
                    false to "status=failed could not start channel screen: ${e.message}"
                }
            }
            is ChannelCatalog.Match.Ambiguous -> {
                val names = match.candidates.take(8)
                    .joinToString(", ") { "${it.displayName} (${it.displayNumber})" }
                false to "status=failed ambiguous channel name; candidates: $names"
            }
            ChannelCatalog.Match.NotFound ->
                false to "status=failed channel not found: $clean (${read.channels.size} channels known)"
        }
    }

    /**
     * Opens the tuner input's own setup activity (manual tuning /
     * transponder entry lives there on vendor builds), else channel
     * settings, else main settings. Opening the screen is all this does.
     */
    fun openTuning(context: Context): Pair<Boolean, String> {
        val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
        val tuners = try {
            manager?.tvInputList.orEmpty().filter { it.type == TvInputInfo.TYPE_TUNER }
        } catch (_: Exception) {
            emptyList()
        }
        for (input in tuners) {
            val setup = input.setupActivity ?: continue
            val component = ComponentName.unflattenFromString(setup) ?: continue
            val intent = Intent()
                .setComponent(component)
                .putExtra(TvInputInfo.EXTRA_INPUT_ID, input.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                val label = try {
                    input.loadLabel(context).toString()
                } catch (_: Exception) {
                    input.id
                }
                return true to "status=unknown opened tuner setup ($label); " +
                    "enter the frequency/transponder on the TV screen"
            } catch (_: Exception) {
                // try next tuner / fall through to settings
            }
        }
        val label = SettingsCatalog.open(context, "channel")
        return if (label != null) {
            true to "status=unknown opened $label; enter the frequency/transponder on the TV screen"
        } else {
            false to "status=failed no tuner setup or channel settings screen found"
        }
    }
}
