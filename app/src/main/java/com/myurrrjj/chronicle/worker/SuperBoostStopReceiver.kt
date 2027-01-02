package com.myurrrjj.chronicle.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.WorkManager
import com.myurrrjj.chronicle.core.work.GalleryWorkOrchestrator

class SuperBoostStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WorkManager.getInstance(context).cancelUniqueWork(GalleryWorkOrchestrator.LANE_INDEX_BOOST)
    }
}