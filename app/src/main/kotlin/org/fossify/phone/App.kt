package org.fossify.phone

import local.phone.android.ShareWithEscale
import org.fossify.commons.FossifyApp

class App : FossifyApp() {
    override fun onCreate() {
        super.onCreate()
        ShareWithEscale.follow(this)
    }
}
