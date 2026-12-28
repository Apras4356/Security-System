package com.securitysystem.v2.widget

import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.securitysystem.v2.SecuritySystemApp
import com.securitysystem.v2.security.BiometricHelper
import kotlinx.coroutines.launch

/**
 * Translucent activity launched by the Home-Screen Widget when biometric-gated Disarm is tapped.
 */
class WidgetActionActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SecuritySystemApp
        val action = intent.getStringExtra(EXTRA_ACTION) ?: "disarm"

        val execute: () -> Unit = {
            lifecycleScope.launch {
                val res = if (action == "arm") app.repository.arm() else app.repository.disarm()
                val msg = if (res.isSuccess) {
                    if (action == "arm") "Arm command sent" else "Disarm command sent"
                } else {
                    res.exceptionOrNull()?.message ?: "Command failed"
                }
                Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
                SecurityWidgetProvider.refreshAll(applicationContext)
                finish()
            }
        }

        if (action == "disarm" && BiometricHelper.canAuthenticate(this)) {
            BiometricHelper.authenticate(
                activity = this,
                title = "Disarm Security System",
                subtitle = "Confirm identity from widget",
                onSuccess = execute,
                onError = { err ->
                    Toast.makeText(applicationContext, err, Toast.LENGTH_SHORT).show()
                    finish()
                }
            )
        } else {
            execute()
        }
    }

    companion object {
        const val EXTRA_ACTION = "extra_action"
    }
}
