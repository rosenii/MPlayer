package com.rosenii.player;

import android.app.Application;

import com.rosenii.player.network.SpiderToastGuard;

/**
 * Second line of the toast guard of Settings -> Subscription source purifier ("block all"), one that needs no
 * reflection: {@code Toast.show()} asks its context for the package name to queue the toast under, and the
 * notification service drops a toast that comes without one. A spider jar is handed this Application, so when
 * the question comes from a toast made by a jar the answer is null. It is written in Java because the
 * platform's declaration is non-null for Kotlin, and it only answers null inside {@code Toast}.
 */
public abstract class SpiderAwareApplication extends Application {
    @Override
    public String getOpPackageName() {
        if (SpiderToastGuard.muteOpPackageName()) {
            return null;
        }
        return super.getOpPackageName();
    }
}
