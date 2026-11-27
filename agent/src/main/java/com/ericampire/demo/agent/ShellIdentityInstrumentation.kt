/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Adapted from github.com/android/appfunctions (agent/ShellIdentityInstrumentation.kt).
 */
package com.ericampire.demo.agent

import android.app.Instrumentation
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import java.util.concurrent.CountDownLatch

/**
 * Started with `adb shell am instrument -w`, this borrows the shell's identity so the app holds
 * android.permission.EXECUTE_APP_FUNCTIONS, then opens [MainActivity]. It stays alive on purpose:
 * the permission lasts only as long as the instrumentation runs.
 */
class ShellIdentityInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        super.onStart()
        var errorMessage: String? = null
        val automation = uiAutomation
        if (automation != null) {
            automation.adoptShellPermissionIdentity("android.permission.EXECUTE_APP_FUNCTIONS")
        } else {
            errorMessage = "UiAutomation is null. Another instrumentation might be running."
        }
        val intent =
            Intent.makeMainActivity(ComponentName(targetContext, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (errorMessage != null) {
            intent.putExtra(MainActivity.EXTRA_INSTRUMENTATION_ERROR, errorMessage)
        }
        targetContext.startActivity(intent)

        try {
            CountDownLatch(1).await()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
