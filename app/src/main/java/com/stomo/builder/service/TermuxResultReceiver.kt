package com.stomo.builder.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.stomo.builder.core.BuildController
import com.stomo.builder.core.TermuxRunner

/**
 * Receives the result of a background RUN_COMMAND. The live log + exit marker are
 * the primary signal; this only surfaces Termux-side launch errors (bad path,
 * permission denied) that never produce a log.
 */
class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result: Bundle? = intent.getBundleExtra(TermuxRunner.RESULT_BUNDLE)
            ?: intent.extras?.getBundle(TermuxRunner.RESULT_BUNDLE)
        if (result == null) return
        val err = result.getInt(TermuxRunner.RESULT_ERR, 0)
        val errmsg = result.getString(TermuxRunner.RESULT_ERRMSG).orEmpty()
        val stderr = result.getString(TermuxRunner.RESULT_STDERR).orEmpty()
        if (err != 0 && errmsg.isNotBlank()) {
            BuildController.log.app("Termux reported: $errmsg ${stderr.take(400)}")
        }
    }
}
