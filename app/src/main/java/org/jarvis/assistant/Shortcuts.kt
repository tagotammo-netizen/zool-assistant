package org.jarvis.assistant

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews

/** The two buttons on the phone's home screen: listen, and talk. */
class ZolWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_zol)
        views.setOnClickPendingIntent(R.id.widgetListen, press(context, LISTEN, 1))
        views.setOnClickPendingIntent(R.id.widgetTalk, press(context, TALK, 2))
        for (id in ids) manager.updateAppWidget(id, views)
    }

    private fun press(context: Context, action: String, code: Int) = PendingIntent.getActivity(context, code,
        Intent(context, AssistActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    companion object {
        const val LISTEN = "org.jarvis.assistant.LISTEN"
        const val TALK = "org.jarvis.assistant.TALK"
    }
}

/**
 * Nothing to see: it starts Zol and closes. It is what opens when Zol is the phone's assistant (holding the home or
 * power button), and what the home-screen buttons press: a moment on screen is what lets Android give him the microphone.
 */
class AssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val service = JarvisService.instance
        if (service == null) startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        else service.summoned(intent?.action)
        finish()
    }
}
