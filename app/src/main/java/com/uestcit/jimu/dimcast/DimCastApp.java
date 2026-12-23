package com.uestcit.jimu.dimcast;

import android.app.Application;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.bridge.DimMediaListenerService;

public class DimCastApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        LogUtils.setDefaultTag("DimCast");
        DimMediaListenerService.ensureEnabled(this);
    }
}
