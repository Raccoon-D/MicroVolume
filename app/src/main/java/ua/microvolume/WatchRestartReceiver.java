package ua.microvolume;

import android.content.*;

public class WatchRestartReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a=i.getAction();
        if(!Intent.ACTION_BOOT_COMPLETED.equals(a)&&!Intent.ACTION_MY_PACKAGE_REPLACED.equals(a))return;
        if(!c.getSharedPreferences("ui",Context.MODE_PRIVATE).getBoolean("watch_enabled",true)||!NightService.permitted(c))return;
        try{c.startForegroundService(new Intent(c,NightService.class));}catch(RuntimeException ignored){}
    }
}
