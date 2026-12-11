/*
* Copyright (C) 2025 The Trigger Contributors
* SPDX-License-Identifier: GPL-3.0-or-later
*/

package app.trigger

import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import app.trigger.DoorReply.ReplyCode
import org.conscrypt.OpenSSLProvider
import java.security.Security

/*
 * Small dialog-like activity started by a home screen shortcut.
 * Opens the door given by EXTRA_DOOR_ID, shows the result and finishes.
 * Dialogs (WiFi, SSH passphrase, permissions) are shown on top if needed.
 */
class OpenDoorActivity : AppCompatActivity(), OnTaskCompleted {
    private var doorId = -1
    private var done = false

    private val runner = DoorActionRunner(
        this,
        this,
        isDoorActive = { !done },
        onActionAborted = { _, _ -> finishAction() },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_open_door)
        setFinishOnTouchOutside(false)

        WifiTools.init(applicationContext)
        BluetoothTools.init(applicationContext)
        if (!Settings.isInitialized()) {
            // do not reload doors if the app is already running (keeps entered SSH passphrases)
            Settings.init(applicationContext)
        }
        Security.insertProviderAt(OpenSSLProvider(), 1)

        doorId = intent.getIntExtra(EXTRA_DOOR_ID, -1)
        val door = Settings.getDoor(doorId)
        if (intent.action != ACTION_OPEN_DOOR || door == null) {
            showMessage(getString(R.string.door_not_found))
            finishAction()
            return
        }

        if (!door.isActionSupported(MainActivity.Action.OPEN_DOOR)) {
            showMessage(getString(R.string.door_open_not_supported, door.name))
            finishAction()
            return
        }

        findViewById<TextView>(R.id.openDoorText).text = getString(R.string.opening_door, door.name)

        // do not trigger the door again on configuration changes
        if (savedInstanceState == null) {
            runner.run(door, MainActivity.Action.OPEN_DOOR)
        }
    }

    override fun onTaskResult(setupId: Int, action: MainActivity.Action, code: ReplyCode, message: String) {
        runOnUiThread {
            if (done || setupId != doorId) {
                // late result (e.g. MQTT) that does not matter anymore
                return@runOnUiThread
            }

            val door = Settings.getDoor(doorId)
            if (door != null) {
                val state = door.parseReply(DoorReply(action, code, message))
                if (state.message.isNotEmpty()) {
                    showMessage("${door.name}: ${state.message}")
                } else {
                    showMessage("${door.name}: ${state.code.name.lowercase()}")
                }
            }

            finishAction()
        }
    }

    private fun finishAction() {
        done = true
        finish()
    }

    override fun onDestroy() {
        // Note: the activity is not finished on configuration changes while
        // the request is running, so the WiFi network is only released when done.
        if (isFinishing) {
            runner.release()
        }
        super.onDestroy()
    }

    private fun showMessage(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
    }

    companion object {
        const val ACTION_OPEN_DOOR = "app.trigger.action.OPEN_DOOR"
        const val EXTRA_DOOR_ID = "door_id"
    }
}
