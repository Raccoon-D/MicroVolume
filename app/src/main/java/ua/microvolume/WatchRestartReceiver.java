package ua.microvolume;

import android.content.*;

public class WatchRestartReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a=i.getAction();
        if(!Intent.ACTION_BOOT_COMPLETED.equals(a)&&!Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)&&!NightService.BOUNDARY.equals(a)&&!android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(a))return;
        if(NightService.enabled(c))NightService.signal(c);
    }
}
