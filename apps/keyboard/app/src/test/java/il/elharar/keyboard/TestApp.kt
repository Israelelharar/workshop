package il.elharar.keyboard

import android.app.Application

/** The app in tests: pictures are made at once, so a render shows the finished look (FirstOpenTest tests the waiting). */
class TestApp : Application() {
    override fun onCreate() { super.onCreate(); Background.on = false }
}
