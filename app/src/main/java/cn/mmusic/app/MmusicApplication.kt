package cn.mmusic.app

import android.app.Application
import cn.mmusic.app.data.telemetry.CrashReporting

/** R-574：应用入口；在其它组件初始化前启动崩溃上报。 */
class MmusicApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporting.init(this)
    }
}
