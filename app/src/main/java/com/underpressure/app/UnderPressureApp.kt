package com.underpressure.app

import android.app.Application
import com.underpressure.app.alarm.AlarmScheduler
import com.underpressure.app.alarm.MedScheduler
import com.underpressure.app.alarm.Notifications

class UnderPressureApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        AlarmScheduler.scheduleAll(this)
        MedScheduler.scheduleAll(this)
    }
}
