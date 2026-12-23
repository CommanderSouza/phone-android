package org.fossify.phone

import local.phone.android.ShareWithEscale
import local.phone.recording.CallRecorder
import org.fossify.commons.FossifyApp

class App : FossifyApp() {
    override fun onCreate() {
        super.onCreate()
        ShareWithEscale.follow(this)
        CallRecorder.follow(this)
    }
}
