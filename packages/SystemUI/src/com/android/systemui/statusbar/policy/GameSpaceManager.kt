/*
 * Copyright (C) 2021 Chaldeaprjkt
 * Copyright (C) 2022-2024 crDroid Android Project
 * Copyright (C) 2025 AxionAOSP Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License
 */

package com.android.systemui.statusbar.policy

import android.app.ActivityTaskManager
import android.app.TaskStackListener
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.RemoteException
import android.os.UserHandle
import android.provider.Settings

import com.android.systemui.dagger.SysUISingleton

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.awaitClose
import javax.inject.Inject

@SysUISingleton
class GameSpaceManager @Inject constructor(
    private val context: Context,
    private val keyguardStateController: KeyguardStateController,
) {
    private val taskManager by lazy { ActivityTaskManager.getService() }
    private val powerManager by lazy { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _activeGame = MutableStateFlow<String?>(null)
    val activeGame: StateFlow<String?> = _activeGame.asStateFlow()

    private val refreshTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var observationJob: Job? = null

    private val taskStackListener = object : TaskStackListener() {
        override fun onTaskStackChanged() = refresh()
        override fun onTaskRemoved(taskId: Int) = refresh()
    }

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> _activeGame.value = null
                Intent.ACTION_SCREEN_ON -> refresh()
            }
        }
    }

    private val keyguardCallback = object : KeyguardStateController.Callback {
        override fun onKeyguardShowingChanged() {
            if (!keyguardStateController.isShowing) refresh()
        }
    }

    init {
        observe()
    }

    fun observe() {
        if (observationJob != null) return

        observationJob = coroutineScope.launch {
            merge(
                refreshTrigger,
                screenAndKeyguardFlow()
            ).collect {
                updateGameState()
            }
        }

        registerReceivers()
    }

    fun unobserve() {
        observationJob?.cancel()
        observationJob = null
        unregisterReceivers()
    }

    fun shouldSuppressFullScreenIntent(): Boolean {
        return Settings.System.getIntForUser(
            context.contentResolver,
            Settings.System.GAMESPACE_SUPPRESS_FULLSCREEN_INTENT, 0,
            UserHandle.USER_CURRENT
        ) == 1 && activeGame.value != null
    }

    private fun refresh() {
        refreshTrigger.tryEmit(Unit)
    }

    private fun registerReceivers() {
        try {
            taskManager.registerTaskStackListener(taskStackListener)
            context.registerReceiver(
                broadcastReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                },
                Context.RECEIVER_NOT_EXPORTED
            )
            keyguardStateController.addCallback(keyguardCallback)
        } catch (_: Exception) {}
    }

    private fun unregisterReceivers() {
        try {
            taskManager.unregisterTaskStackListener(taskStackListener)
            context.unregisterReceiver(broadcastReceiver)
            keyguardStateController.removeCallback(keyguardCallback)
        } catch (_: Exception) {}
    }

    private fun screenAndKeyguardFlow(): Flow<Unit> = callbackFlow {
        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                trySend(Unit)
            }
        }

        val callback = object : KeyguardStateController.Callback {
            override fun onKeyguardShowingChanged() {
                trySend(Unit)
            }
        }

        // A failure here would surface as an uncaught exception in the collecting scope
        val registered = runCatching {
            context.registerReceiver(receiver, screenFilter, Context.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        keyguardStateController.addCallback(callback)
        awaitClose {
            if (registered) runCatching { context.unregisterReceiver(receiver) }
            keyguardStateController.removeCallback(callback)
        }
    }

    private suspend fun updateGameState() {
        if (!powerManager.isInteractive || keyguardStateController.isShowing) {
            if (_activeGame.value != null) {
                _activeGame.value = null
                dispatchGameState()
            }
            return
        }

        val currentPackage = getForegroundPackage()
        val isGame = currentPackage != null && isInGameList(currentPackage)

        if (_activeGame.value != currentPackage && isGame) {
            _activeGame.value = currentPackage
            dispatchGameState()
        } else if (!isGame && _activeGame.value != null) {
            _activeGame.value = null
            dispatchGameState()
        }
    }

    private suspend fun getForegroundPackage(): String? = withContext(Dispatchers.IO) {
        try {
            taskManager.focusedRootTaskInfo?.topActivity?.packageName
        } catch (e: RemoteException) {
            null
        }
    }

    private fun isInGameList(packageName: String): Boolean {
        val games = Settings.System.getStringForUser(
            context.contentResolver,
            Settings.System.GAMESPACE_GAME_LIST,
            UserHandle.USER_CURRENT
        ) ?: return false

        return games.split(";").mapNotNull {
            it.substringBefore('=').takeIf(String::isNotBlank)
        }.toSet().contains(packageName)
    }

    private fun dispatchGameState() {
        // Game sessions are driven by the framework GameSpaceService (system_server), which
        // starts io.chaldeaprjkt.gamespace's SessionService. Nothing is broadcast from here;
        // activeGame is only kept for shouldSuppressFullScreenIntent().
    }
}
