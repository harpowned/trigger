/*
* Copyright (C) 2025 The Trigger Contributors
* SPDX-License-Identifier: GPL-3.0-or-later
*/

package app.trigger

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.trigger.DoorStatus.StateCode
import kotlin.math.min

/*
 * Home screen shortcuts that open a door directly via OpenDoorActivity.
 */
object DoorShortcuts {
    private const val TAG = "DoorShortcuts"
    private const val ID_PREFIX = "open_door_"
    private const val ICON_SIZE = 192

    // OpenDoorActivity is not exported. Launchers can only start it
    // through the ShortcutManager API that is available since Android 8.
    fun isSupported(context: Context): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            && ShortcutManagerCompat.isRequestPinShortcutSupported(context)
    }

    // Ask the launcher to pin a shortcut that opens the given door.
    fun requestPin(context: Context, door: Door): Boolean {
        if (!isSupported(context)) {
            return false
        }
        return ShortcutManagerCompat.requestPinShortcut(context, build(context, door), null)
    }

    // Update labels of pinned shortcuts and disable shortcuts of removed doors.
    fun sync(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        try {
            val pinned = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
            val toUpdate = ArrayList<ShortcutInfoCompat>()
            val toEnable = ArrayList<ShortcutInfoCompat>()
            val toDisable = ArrayList<String>()

            for (shortcut in pinned) {
                val doorId = shortcut.id.removePrefix(ID_PREFIX).toIntOrNull() ?: continue
                val door = Settings.getDoor(doorId)
                if (door == null) {
                    if (shortcut.isEnabled) {
                        toDisable.add(shortcut.id)
                    }
                } else {
                    val info = build(context, door)
                    if (!shortcut.isEnabled) {
                        toEnable.add(info)
                    } else if (shortcut.shortLabel != info.shortLabel) {
                        toUpdate.add(info)
                    }
                }
            }

            if (toDisable.isNotEmpty()) {
                ShortcutManagerCompat.disableShortcuts(context, toDisable,
                    context.getString(R.string.shortcut_door_removed))
            }
            if (toEnable.isNotEmpty()) {
                ShortcutManagerCompat.enableShortcuts(context, toEnable)
            }
            if (toUpdate.isNotEmpty()) {
                ShortcutManagerCompat.updateShortcuts(context, toUpdate)
            }
        } catch (e: Exception) {
            // e.g. rate limiting
            Log.w(TAG, "Failed to update shortcuts: $e")
        }
    }

    private fun build(context: Context, door: Door): ShortcutInfoCompat {
        val intent = Intent(context, OpenDoorActivity::class.java)
            .setAction(OpenDoorActivity.ACTION_OPEN_DOOR)
            .putExtra(OpenDoorActivity.EXTRA_DOOR_ID, door.id)

        val image = door.getStateImage(StateCode.OPEN)
        val icon = if (image != null) {
            IconCompat.createWithBitmap(squareIcon(image))
        } else {
            IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        }

        return ShortcutInfoCompat.Builder(context, ID_PREFIX + door.id)
            .setShortLabel(door.name)
            .setLongLabel(context.getString(R.string.shortcut_open_door, door.name))
            .setIcon(icon)
            .setIntent(intent)
            .build()
    }

    // center crop and scale down the custom door image
    private fun squareIcon(bitmap: Bitmap): Bitmap {
        val size = min(bitmap.width, bitmap.height)
        val x = (bitmap.width - size) / 2
        val y = (bitmap.height - size) / 2
        val cropped = Bitmap.createBitmap(bitmap, x, y, size, size)
        return if (size > ICON_SIZE) {
            Bitmap.createScaledBitmap(cropped, ICON_SIZE, ICON_SIZE, true)
        } else {
            cropped
        }
    }
}
