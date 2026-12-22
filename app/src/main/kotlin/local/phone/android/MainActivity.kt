package local.phone.android

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import org.fossify.phone.activities.SplashActivity

/** Where Escale opens the app, by the same name as in the others it works with. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, SplashActivity::class.java))
        finish()
    }
}
