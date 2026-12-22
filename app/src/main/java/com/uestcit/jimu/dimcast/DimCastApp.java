package com.uestcit.jimu.dimcast;

import android.app.Application;
import com.ecarx.log.LogUtils;

public class DimCastApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        LogUtils.setDefaultTag("DimCast");
    }
}
