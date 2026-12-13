package com.studylock.app

import android.app.Application
import com.studylock.app.di.AppContainer

class StudyLockApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.start()
    }
}
