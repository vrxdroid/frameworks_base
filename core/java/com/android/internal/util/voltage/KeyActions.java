/*
 * SPDX-FileCopyrightText: VoltageRx
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.internal.util.voltage;

import android.content.Context;
import android.content.Intent;
import android.os.RemoteException;
import android.os.UserHandle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.WindowManagerGlobal;

/**
 * LineageOS's key actions (as Remixer stores them, e.g. in
 * {@link Settings.System#KEY_EDGE_LONG_SWIPE_ACTION}), run through VoltageOS's helpers.
 * SystemUI uses them for the edge long swipe, the window manager for the three finger swipe.
 */
public final class KeyActions {

    public static final int NOTHING = 0;
    private static final int MENU = 1;
    private static final int APP_SWITCH = 2;
    private static final int SEARCH = 3;
    private static final int VOICE_SEARCH = 4;
    private static final int IN_APP_SEARCH = 5;
    private static final int LAUNCH_CAMERA = 6;
    private static final int SLEEP = 7;
    private static final int LAST_APP = 8;
    private static final int SPLIT_SCREEN = 9;
    private static final int KILL_APP = 10;
    private static final int PLAY_PAUSE_MUSIC = 11;
    private static final int SCREENSHOT = 12;
    private static final int PARTIAL_SCREENSHOT = 13;
    private static final int CYCLE_RINGER_MODE = 14;
    private static final int TORCH = 15;
    public static final int VOLUME_PANEL = 16;
    private static final int CLEAR_ALL_NOTIFICATIONS = 17;
    private static final int NOTIFICATIONS = 18;
    private static final int QS_PANEL = 19;
    // VoltageRx additions, after the Lineage ids
    private static final int POWER_MENU = 20;
    private static final int FORWARD = 21;

    /** Custom window manager action that moves the focused app into split screen. */
    public static final String INTENT_SPLIT_SCREEN = "action_handler_split_screen";

    private KeyActions() {}

    /** The edge long swipe action the user picked, VOLUME_PANEL by default like RR. */
    public static int edgeLongSwipe(Context context) {
        return Settings.System.getIntForUser(context.getContentResolver(),
                Settings.System.KEY_EDGE_LONG_SWIPE_ACTION, VOLUME_PANEL, UserHandle.USER_CURRENT);
    }

    /** The three finger swipe action the user picked, NOTHING by default. */
    public static int threeFingersSwipe(Context context) {
        return Settings.System.getIntForUser(context.getContentResolver(),
                Settings.System.KEY_THREE_FINGERS_SWIPE_ACTION, NOTHING, UserHandle.USER_CURRENT);
    }

    /** Whether {@link #perform} can run this action; if not, the gesture is a plain back. */
    public static boolean isSupported(int action) {
        return action > NOTHING && action <= FORWARD;
    }

    /** Runs the action. Returns false when it isn't supported, so the caller goes back. */
    public static boolean perform(Context context, int action) {
        if (!isSupported(action)) {
            return false;
        }
        switch (action) {
            case MENU -> VoltageUtils.sendKeycode(context, KeyEvent.KEYCODE_MENU);
            case APP_SWITCH -> VoltageUtils.sendKeycode(context, KeyEvent.KEYCODE_APP_SWITCH);
            case SEARCH -> VoltageUtils.launchAssist(context);
            case VOICE_SEARCH -> VoltageUtils.launchVoiceSearch(context);
            case IN_APP_SEARCH -> VoltageUtils.sendKeycode(context, KeyEvent.KEYCODE_SEARCH);
            case LAUNCH_CAMERA -> VoltageUtils.launchCamera(context);
            case SLEEP -> VoltageUtils.switchScreenOff(context);
            case LAST_APP -> VoltageUtils.switchToLastApp(context);
            case KILL_APP -> VoltageUtils.killForegroundApp();
            case PLAY_PAUSE_MUSIC ->
                    VoltageUtils.sendKeycode(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            case SCREENSHOT -> VoltageUtils.takeScreenshot();
            case PARTIAL_SCREENSHOT -> VoltageUtils.takeRegionScreenshot();
            case SPLIT_SCREEN -> splitScreen();
            case CYCLE_RINGER_MODE -> VoltageUtils.toggleRingerModes(context);
            case TORCH -> VoltageUtils.toggleCameraFlash();
            case VOLUME_PANEL -> VoltageUtils.toggleVolumePanel(context);
            case CLEAR_ALL_NOTIFICATIONS -> VoltageUtils.clearAllNotifications();
            case NOTIFICATIONS -> VoltageUtils.toggleNotifications();
            case QS_PANEL -> VoltageUtils.toggleQsPanel();
            case POWER_MENU -> VoltageUtils.showPowerMenu();
            case FORWARD -> VoltageUtils.sendKeycode(context, KeyEvent.KEYCODE_FORWARD);
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void splitScreen() {
        try {
            WindowManagerGlobal.getWindowManagerService().sendCustomAction(
                    new Intent(INTENT_SPLIT_SCREEN));
        } catch (RemoteException | SecurityException e) {
            // window manager died, or the caller isn't the system or the status bar
        }
    }
}
